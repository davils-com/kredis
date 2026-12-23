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

import com.davils.kore.core.failure.attempted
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
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Buffer
import kotlinx.io.bytestring.decodeToString
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.ComparableTimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class Connection(
    val id: Long,
    val node: String,
    private val channel: TransportChannel,
    private val settings: ConnectionSettings,
    private val timeSource: TimeSource.WithComparableMarks,
    private val listener: ConnectionListener,
    private val diagnostics: Diagnostics,
) {
    private val pending = ConcurrentLinkedQueue<PendingReply>()

    private val broken = AtomicReference<ClientFailure?>(null)

    private val ended = CompletableDeferred<Unit>()

    private val outbox = Outbox(
        channel = channel,
        pending = pending,
        failure = { broken.load() },
        broken = ::brokenBy,
        deadline = settings.writeTimeout,
    )

    private val lastActivity = AtomicReference(timeSource.markNow())

    private val unanswered = AtomicInt(0)

    private val reader = RespReader(input = ::fill, limits = settings.limits)

    private val inbox = PushBuffer(capacity = settings.pushCapacity, maxBytes = settings.pushBytes) {
        listener.pushDropped(id)
    }

    private val readerJob = AtomicReference<Job?>(null)

    private val negotiated = AtomicReference<ServerInfo?>(null)

    private val subscriber = AtomicBoolean(false)

    val pushes: Flow<Reply.Push> get() = inbox.pushes

    val isOpen: Boolean get() = broken.load() == null

    val failure: ClientFailure? get() = broken.load()

    val outstanding: Int get() = outbox.waiting + pending.size

    val bufferedBytes: Long get() = inbox.bytes

    val info: ServerInfo? get() = negotiated.load()

    val protocol: Protocol? get() = info?.protocol

    val quietSince: ComparableTimeMark get() = lastActivity.load()

    suspend fun exchange(frames: List<Frame>): List<Outcome<Reply, ClientFailure>> {
        val submission = Submission(frames, isAnswered = true)
        outbox.send(submission)
        try {
            return submission.replies()
        } finally {
            if (submission.isAbandoned) abandoned()
        }
    }

    suspend fun single(frame: Frame): Outcome<Reply, ClientFailure> = exchange(listOf(frame)).single()

    suspend fun post(frames: List<Frame>): Outcome<Unit, ClientFailure> {
        val submission = Submission(frames = frames, isAnswered = false, isExpecting = subscriber.load())
        outbox.send(submission)
        return submission.written()
    }

    fun negotiate(info: ServerInfo) {
        negotiated.store(info)
    }

    fun start(scope: CoroutineScope) {
        outbox.start(scope)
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

    fun whenEnded(action: () -> Unit) {
        ended.invokeOnCompletion { action() }
    }

    private fun brokenBy(written: TransportWrite.Failed): ClientFailure {
        val failure = ClientFailure.Connection(Phase.Write, diagnostics.of(written.reason))
        breakWith(failure)
        return failure
    }

    private suspend fun fill(buffer: Buffer): RespFill = when (val read = channel.read(buffer)) {
        is TransportRead.Read -> RespFill.Filled
        is TransportRead.Ended -> RespFill.Ended(read.reason)
    }

    private suspend fun readLoop() {
        var ended: ClientFailure = ClientFailure.Closed
        try {
            val read = attempted { readAll() }
            read.onFailure { cause ->
                listener.unreadable(cause)
                breakWith(unreadable())
            }
        } catch (fatal: VirtualMachineError) {
            ended = unreadable()
            throw fatal
        } finally {
            breakWith(ended)
        }
    }

    private fun unreadable(): ClientFailure = ClientFailure.Protocol(diagnostics.of(UNREADABLE))

    private suspend fun readAll() {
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

    private fun abandoned() {
        if (unanswered.incrementAndFetch() < MAX_UNANSWERED) return
        breakWith(ClientFailure.Connection(Phase.Reply, diagnostics.of(SILENT)))
    }

    private fun deliver(reply: Reply) {
        lastActivity.store(timeSource.markNow())
        unanswered.store(0)
        val push = reply as? Reply.Push ?: subscriptionOf(reply)
        if (push != null) return pushed(push)
        answered(reply)
    }

    private fun pushed(push: Reply.Push) {
        confirmed(push)
        buffer(push)
    }

    private fun confirmed(push: Reply.Push) {
        val head = pending.peek()
        val expectation = head?.expectation ?: return
        val isConfirming = expectation.kind == kindOf(push.elements) && expectation.confirm()
        if (!isConfirming || !pending.remove(head)) return
        head.complete(Outcome.Success(push))
    }

    private fun answered(reply: Reply) {
        val head = answerable(isError = reply is Reply.Error)
        if (head == null) return breakWith(ClientFailure.Protocol(diagnostics.of(UNEXPECTED_REPLY)))
        val refusal = head.expectation?.refusalOf(reply)
        head.complete(Outcome.Success(reply))
        if (refusal != null) return buffer(refusal)
        if (head.isOrphaned) listener.orphaned(id)
    }

    private fun answerable(isError: Boolean): PendingReply? {
        while (true) {
            val head = pending.poll() ?: return null
            if (isError || head.expectation == null) return head
            head.complete(Outcome.Success(Reply.Nil))
        }
    }

    private fun kindOf(elements: List<Reply>): String? {
        val first = elements.firstOrNull() as? Reply.Bulk
        return first?.run { value.decodeToString() }
    }

    private fun buffer(push: Reply.Push) {
        if (!settings.isListened) return breakWith(ClientFailure.Protocol(diagnostics.of(UNEXPECTED_PUSH)))
        inbox.offer(push, reader.size)
    }

    private fun subscriptionOf(reply: Reply): Reply.Push? {
        val items = (reply as? Reply.Elements)?.items.takeIf { subscriber.load() }
        val kind = items?.let(::kindOf)
        return items?.let(Reply::Push).takeIf { kind in SUBSCRIPTIONS }
    }

    private fun breakWith(failure: ClientFailure) {
        if (!broken.compareAndSet(null, failure)) return
        ended.complete(Unit)
        channel.close()
        readerJob.load()?.cancel()
        inbox.close()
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
        private const val UNEXPECTED_PUSH: String = "the server sent a push message to a connection nobody listens to"
        private const val UNREADABLE: String = "the reply could not be read"
        private const val MAX_UNANSWERED: Int = 16
        private const val SILENT: String = "the server left $MAX_UNANSWERED calls in a row unanswered"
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
