/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kredis.patterns.internal

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kredis.commands.stream.PendingEntry
import com.davils.kredis.commands.stream.StreamEntry
import com.davils.kredis.commands.stream.StreamId
import com.davils.kredis.commands.stream.Streams
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.queue.DeadLetterReason
import com.davils.kredis.patterns.queue.Delivery
import com.davils.kredis.patterns.queue.QueueConfiguration
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.ComparableTimeMark

internal class Consumer<V>(
    private val configuration: QueueConfiguration,
    private val keys: QueueKeys,
    private val commands: BlockingCommands,
    private val codec: Codec<V>,
    private val graveyard: Graveyard,
    private val telemetry: Telemetry,
    private val sink: SendChannel<Delivery<V>>,
) {
    private val pacer = Pacer(configuration.backoff)

    suspend fun run() {
        val consumed = attempted { consumed() }
        consumed.onFailure { cause ->
            telemetry.unexpected(Telemetry.CONSUMER, cause)
            throw cause
        }
    }

    private suspend fun consumed() {
        while (true) {
            val interruption = session()
            if (!interruption.isFruitless) pacer.reset()
            val pause = pacer.next()
            telemetry.counted(Outcomes.INTERRUPTED)
            telemetry.emit {
                PatternEvent.ConsumerInterrupted(
                    source = telemetry.source,
                    failure = interruption.failure,
                    attempt = pacer.attempt - 1,
                )
            }
            delay(pause)
        }
    }

    private suspend fun session(): Interruption {
        val created = commands.execute(
            Streams.createGroup(
                key = keys.stream,
                group = configuration.group,
                id = StreamId.ZERO,
                isCreatingStream = true,
            ),
        )
        val failure = created.failureOrNull()?.takeUnless(::isExisting)
        if (failure != null) return Interruption(failure, isFruitless = true)
        return served(isFruitless = true)
    }

    private tailrec suspend fun served(isFruitless: Boolean): Interruption {
        val read = reclaim().flatMap { read() }
        val failure = read.failureOrNull() ?: return served(isFruitless = false)
        return Interruption(failure, isFruitless)
    }

    private suspend fun reclaim(): Outcome<Unit, ClientFailure> {
        val pending = commands.execute(
            Streams.pendingEntries(
                key = keys.stream,
                group = configuration.group,
                count = configuration.batchSize,
                minIdle = configuration.visibilityTimeout,
            ),
        )
        return pending.flatMap { entries -> reclaimed(entries) }
    }

    private suspend fun reclaimed(entries: List<PendingEntry>): Outcome<Unit, ClientFailure> {
        val (exhausted, retried) = entries.partition { entry -> entry.deliveries >= configuration.maxDeliveries }
        exhausted.forEach { entry ->
            graveyard.bury(id = entry.id, deliveries = entry.deliveries, reason = DeadLetterReason.Exhausted)
        }
        if (retried.isEmpty()) return Outcome.Success(Unit)
        val claimed = commands.execute(
            Streams.claim(
                key = keys.stream,
                group = configuration.group,
                consumer = configuration.consumer,
                minIdle = configuration.visibilityTimeout,
                ids = retried.map { entry -> entry.id },
            ),
        )
        val attempts = retried.associate { entry -> entry.id to entry.deliveries + 1 }
        return delivered(claimed) { id -> attempts[id] ?: FIRST_ATTEMPT }
    }

    private suspend fun read(): Outcome<Unit, ClientFailure> {
        val read = commands.block(
            Streams.blockingReadGroup(
                group = configuration.group,
                consumer = configuration.consumer,
                streams = mapOf(keys.stream to StreamId.UNDELIVERED),
                timeout = configuration.blockTimeout,
                count = configuration.batchSize,
            ),
        )
        val entries = read.map { messages -> messages.flatMap { message -> message.entries } }
        return delivered(entries) { FIRST_ATTEMPT }
    }

    private suspend inline fun delivered(
        entries: Outcome<List<StreamEntry>, ClientFailure>,
        attemptOf: (StreamId) -> Long,
    ): Outcome<Unit, ClientFailure> = entries.map { list ->
        val deadline = configuration.timeSource.markNow() + configuration.handout
        list.forEach { entry ->
            handed(
                entry = entry,
                attempt = attemptOf(entry.id),
                deadline = deadline,
            )
        }
    }

    private suspend fun handed(entry: StreamEntry, attempt: Long, deadline: ComparableTimeMark) {
        when (val decoded = decodedOf(entry)) {
            is DecodeResult.Decoded -> {
                offered(Delivery(entry.id, decoded.value, attempt), deadline)
            }

            is DecodeResult.Rejected -> {
                graveyard.bury(id = entry.id, deliveries = attempt, reason = DeadLetterReason.Unreadable)
            }
        }
    }

    private suspend fun offered(delivery: Delivery<V>, deadline: ComparableTimeMark) {
        val remaining = -deadline.elapsedNow()
        val handed = withTimeoutOrNull(remaining) {
            telemetry.counted(Outcomes.DELIVERED)
            sink.send(delivery)
        }
        if (handed == null) telemetry.counted(Outcomes.EXPIRED)
    }

    private fun decodedOf(entry: StreamEntry): DecodeResult<V> {
        val payload = entry.fields[QueueKeys.PAYLOAD] ?: return MISSING
        val decoded = isolated { payload.decode(codec) }
        decoded.onFailure { cause -> telemetry.unexpected(Telemetry.CONSUMER, cause) }
        return decoded.getOrElse { UNDECODABLE }
    }

    private fun isExisting(failure: ClientFailure): Boolean =
        failure is ClientFailure.Server && failure.code == ErrorCode.BusyGroup

    private companion object {
        private const val FIRST_ATTEMPT: Long = 1

        private val MISSING: DecodeResult.Rejected = DecodeResult.Rejected("no payload")

        private val UNDECODABLE: DecodeResult.Rejected = DecodeResult.Rejected("the codec failed")
    }
}
