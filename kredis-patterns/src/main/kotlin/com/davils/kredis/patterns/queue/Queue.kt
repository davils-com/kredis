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

package com.davils.kredis.patterns.queue

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.commands.stream.StreamId
import com.davils.kredis.commands.stream.StreamTrim
import com.davils.kredis.commands.stream.Streams
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.internal.Consumer
import com.davils.kredis.patterns.internal.Graveyard
import com.davils.kredis.patterns.internal.QueueKeys
import com.davils.kredis.patterns.internal.QueueScripts
import com.davils.kredis.patterns.internal.Telemetry
import com.davils.kredis.scripting.evaluate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow

/**
 * A work queue on a stream of Redis, shared by a consumer group: every entry goes to one consumer of the group and
 * stays pending until it is acknowledged. An entry left pending past the visibility timeout, by a consumer that
 * crashed or is too slow, is claimed again and delivered once more; after the most deliveries, or when a consumer
 * rejects it or its payload cannot be decoded, it moves to the dead letters, a stream of its own that keeps its
 * fields together with its origin, its deliveries and the reason. Acknowledging and burying run as Lua scripts, so
 * an entry is never both pending and dead. Delivery is at least once: a consumer that crashes after its work but
 * before its acknowledgement gets the entry again.
 *
 * A queue is safe to use from many coroutines at once. It holds no coroutine of its own; [consume] reads in the
 * coroutine of its collector.
 *
 * @param V the type of the values.
 * @property configuration the configuration.
 * @param commands what runs the commands; blocking reads borrow a connection of their own.
 * @param codec turns values into payloads and back.
 * @since 1.0.0
 */
public class Queue<V> internal constructor(
    public val configuration: QueueConfiguration,
    private val commands: BlockingCommands,
    private val codec: Codec<V>,
) {
    private val keys = QueueKeys(prefix = configuration.prefix, name = configuration.name)

    private val telemetry = Telemetry(
        pattern = Telemetry.QUEUE,
        source = configuration.name,
        registry = configuration.meters,
        bus = configuration.events,
        logger = configuration.logger,
        failures = configuration.failures,
    )

    private val graveyard = Graveyard(
        keys = keys,
        group = configuration.group,
        commands = commands,
        telemetry = telemetry,
    )

    /**
     * The key of the stream of the queue.
     *
     * @since 1.0.0
     */
    public val stream: Key get() = keys.stream

    /**
     * The key of the stream of the dead letters.
     *
     * @since 1.0.0
     */
    public val deadLetters: Key get() = keys.dead

    /**
     * Appends [value] to the queue. `XADD` is never tried again once it may have reached the server, so a failure
     * leaves it unknown whether the value was appended.
     *
     * @param value the value, encoded through the codec of the queue; what the codec throws is thrown on.
     * @return the id of the new entry, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun enqueue(value: V): Outcome<StreamId, ClientFailure> {
        val added = commands.execute(
            Streams.add(
                key = keys.stream,
                fields = mapOf(QueueKeys.PAYLOAD to Value.of(value, codec)),
                trim = configuration.maxLength?.let { length -> StreamTrim.MaxLength(length, isApproximate = true) },
            ),
        )
        return added.flatMap { id -> id?.let { present -> Outcome.Success(present) } ?: Outcome.Failure(MISSING_ID) }
    }

    /**
     * A cold flow of the deliveries of this consumer. While it is collected it joins the consumer group, creating
     * the stream and the group when they are missing, reclaims stale entries, buries exhausted ones and waits for
     * new ones on a connection of its own. A failure of Redis does not end the flow: the consumer reads again after
     * the backoff of the queue and reports a [com.davils.kredis.patterns.PatternEvent.ConsumerInterrupted]. A
     * delivery is handed on only when the collector asks for it.
     *
     * @return the deliveries; the flow ends only when its collector stops.
     * @since 1.0.0
     */
    public fun consume(): Flow<Delivery<V>> {
        val deliveries = channelFlow {
            val consumer = Consumer(
                configuration = configuration,
                keys = keys,
                commands = commands,
                codec = codec,
                graveyard = graveyard,
                telemetry = telemetry,
                sink = this,
            )
            consumer.run()
        }
        return deliveries.buffer(Channel.RENDEZVOUS)
    }

    /**
     * Acknowledges [delivery] and deletes its entry from the stream.
     *
     * @param delivery the delivery.
     * @return whether the entry was still pending, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun acknowledge(delivery: Delivery<V>): Outcome<Boolean, ClientFailure> = commands.evaluate(
        script = QueueScripts.acknowledge,
        keys = listOf(keys.stream),
        arguments = listOf(Value.of(configuration.group), Value.of(delivery.id.text)),
    )

    /**
     * Moves [delivery] to the dead letters at once, as [DeadLetterReason.Rejected].
     *
     * @param delivery the delivery.
     * @return whether the entry was still pending and moved, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun reject(delivery: Delivery<V>): Outcome<Boolean, ClientFailure> =
        graveyard.bury(id = delivery.id, deliveries = delivery.attempt, reason = DeadLetterReason.Rejected)

    override fun toString(): String = "Queue(${configuration.name}, ${configuration.group})"

    private companion object {
        private val MISSING_ID: ClientFailure = ClientFailure.Decode("XADD")
    }
}
