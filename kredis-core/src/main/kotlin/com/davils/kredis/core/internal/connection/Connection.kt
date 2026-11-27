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

package com.davils.kredis.core.internal.connection

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.connection.Heartbeat
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.protocol.RespFill
import com.davils.kredis.core.internal.protocol.RespRead
import com.davils.kredis.core.internal.protocol.RespReader
import com.davils.kredis.core.internal.protocol.RespWriter
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Buffer
import kotlinx.io.bytestring.decodeToString
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class Connection(
    val id: Long,
    val node: String,
    private val channel: TransportChannel,
    limits: ReplyLimits,
    private val timeSource: TimeSource.WithComparableMarks,
    private val listener: ConnectionListener,
    private val diagnostics: Diagnostics,
    pushCapacity: Int,
) {
    private val writeLock = Mutex()

    private val pending = ConcurrentLinkedQueue<PendingReply>()

    private val broken = AtomicReference<ClientFailure?>(null)

    private val lastActivity = AtomicReference(timeSource.markNow())

    private val reader = RespReader(input = ::fill, limits = limits)

    private val pushChannel = Channel<Reply.Push>(
        capacity = pushCapacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
        onUndeliveredElement = { listener.pushDropped(id) },
    )

    private val readerJob = AtomicReference<Job?>(null)

    private val negotiated = AtomicReference<ServerInfo?>(null)

    private val subscriber = AtomicBoolean(false)

    val pushes: ReceiveChannel<Reply.Push> get() = pushChannel

    val isOpen: Boolean get() = broken.load() == null

    val failure: ClientFailure? get() = broken.load()

    val outstanding: Int get() = pending.size

    val info: ServerInfo? get() = negotiated.load()

    val protocol: Protocol? get() = info?.protocol

    val quietSince: ComparableTimeMark get() = lastActivity.load()

    suspend fun exchange(frames: List<Frame>): List<Outcome<Reply, ClientFailure>> {
        val entries = List(frames.size) { PendingReply() }
        writeLock.withLock { withContext(NonCancellable) { send(frames, entries) } }
        return entries.map { entry -> entry.await() }
    }

    suspend fun single(frame: Frame): Outcome<Reply, ClientFailure> = exchange(listOf(frame)).single()

    suspend fun post(frames: List<Frame>): Outcome<Unit, ClientFailure> =
        writeLock.withLock { withContext(NonCancellable) { posted(frames) } }

    fun negotiate(info: ServerInfo) {
        negotiated.store(info)
    }

    fun start(scope: CoroutineScope) {
        val job = scope.launch(start = CoroutineStart.LAZY) { readLoop() }
        if (!readerJob.compareAndSet(null, job)) return
        job.start()
    }

    suspend fun beat(heartbeat: Heartbeat) {
        if (!isOpen || quietSince.elapsedNow() < heartbeat.interval) return
        val answered = withTimeoutOrNull(heartbeat.timeout) { single(PING) }
        if (answered != null) return
        breakWith(ClientFailure.Timeout(heartbeat.timeout, Phase.Reply))
    }

    fun close() {
        breakWith(ClientFailure.Closed)
    }

    private suspend fun posted(frames: List<Frame>): Outcome<Unit, ClientFailure> {
        val current = broken.load()
        if (current != null) return Outcome.Failure(current)
        val written = RespWriter.writeAll(frames).use { buffer -> channel.write(buffer) }
        return outcomeOf(written)
    }

    private fun outcomeOf(written: TransportWrite): Outcome<Unit, ClientFailure> = when (written) {
        TransportWrite.Written -> {
            Outcome.Success(Unit)
        }

        is TransportWrite.Failed -> {
            val failure = ClientFailure.Connection(Phase.Write, diagnostics.of(written.reason))
            breakWith(failure)
            Outcome.Failure(failure)
        }
    }

    private suspend fun send(frames: List<Frame>, entries: List<PendingReply>) {
        entries.forEach(pending::add)
        val current = broken.load()
        if (current != null) return failPending(current)
        val written = RespWriter.writeAll(frames).use { buffer -> channel.write(buffer) }
        val failed = written as? TransportWrite.Failed ?: return
        breakWith(ClientFailure.Connection(Phase.Write, diagnostics.of(failed.reason)))
    }

    private suspend fun fill(buffer: Buffer): RespFill = when (val read = channel.read(buffer)) {
        is TransportRead.Read -> RespFill.Filled
        is TransportRead.Ended -> RespFill.Ended(read.reason)
    }

    private suspend fun readLoop() {
        while (isOpen) {
            when (val read = reader.read()) {
                is RespRead.Frame -> deliver(read.reply)
                is RespRead.Malformed -> breakWith(ClientFailure.Protocol(diagnostics.of(read.reason)))
                is RespRead.Ended -> breakWith(ClientFailure.Connection(Phase.Reply, diagnostics.of(read.reason)))
            }
        }
    }

    fun subscribe() {
        subscriber.store(true)
    }

    private fun deliver(reply: Reply) {
        lastActivity.store(timeSource.markNow())
        val push = reply as? Reply.Push ?: subscriptionOf(reply)
        if (push != null) {
            pushChannel.trySend(push)
            return
        }
        val entry = pending.poll()
        if (entry == null) return breakWith(ClientFailure.Protocol(diagnostics.of(UNEXPECTED_REPLY)))
        entry.complete(Outcome.Success(reply))
        if (entry.isOrphaned) listener.orphaned(id)
    }

    private fun subscriptionOf(reply: Reply): Reply.Push? {
        val items = (reply as? Reply.Elements)?.items.takeIf { subscriber.load() }
        val kind = (items?.firstOrNull() as? Reply.Bulk)?.run { value.decodeToString() }
        return items?.let(Reply::Push).takeIf { kind in SUBSCRIPTIONS }
    }

    private fun breakWith(failure: ClientFailure) {
        if (!broken.compareAndSet(null, failure)) return
        channel.close()
        readerJob.load()?.cancel()
        pushChannel.close()
        failPending(failure)
        if (failure != ClientFailure.Closed) listener.lost(node, id, failure)
    }

    private fun failPending(failure: ClientFailure) {
        while (true) {
            val entry = pending.poll() ?: return
            entry.complete(Outcome.Failure(failure))
        }
    }

    private companion object {
        private const val UNEXPECTED_REPLY: String = "the server sent a reply nobody asked for"
        private val SUBSCRIPTIONS: Set<String> = setOf(
            "message",
            "pmessage",
            "smessage",
            "subscribe",
            "psubscribe",
            "ssubscribe",
            "unsubscribe",
            "punsubscribe",
            "sunsubscribe",
        )
        private val PING: Frame = Frame.of("PING")
    }
}
