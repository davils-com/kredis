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
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportWrite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Buffer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

@OptIn(ExperimentalAtomicApi::class)
internal class Outbox(
    private val channel: TransportChannel,
    private val pending: ConcurrentLinkedQueue<PendingReply>,
    private val failure: () -> ClientFailure?,
    private val broken: (TransportWrite.Failed) -> ClientFailure,
    private val deadline: Duration,
) {
    private val writing = Mutex()

    private val queued = ConcurrentLinkedQueue<Submission>()

    private val home = AtomicReference<CoroutineScope?>(null)

    val waiting: Int get() = queued.size

    fun start(scope: CoroutineScope) {
        val _ = home.compareAndExchange(expectedValue = null, newValue = scope)
    }

    suspend fun send(submission: Submission) {
        queued.add(submission)
        if (!writing.tryLock()) return
        val scope = home.load() ?: return withContext(NonCancellable) { drain() }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { drain() } }
    }

    private suspend fun drain() {
        do {
            while (queued.isNotEmpty()) batch()
            writing.unlock()
        } while (queued.isNotEmpty() && writing.tryLock())
    }

    private suspend fun batch() {
        val taken = taken()
        if (taken.isEmpty()) return
        val outcome = Buffer().use { buffer ->
            taken.forEach { submission -> submission.moveTo(buffer) }
            sent(buffer, taken)
        }
        taken.forEach { submission -> submission.settle(outcome) }
    }

    private fun taken(): List<Submission> {
        val taken = mutableListOf<Submission>()
        var size = 0L
        var frames = 0
        while (true) {
            val next = queued.peek() ?: return taken
            val isFitting = size + next.size <= MAX_BATCH_BYTES && frames + next.frames <= MAX_BATCH_FRAMES
            if (!isFitting && taken.isNotEmpty()) return taken
            if (next.take()) {
                next.entries.forEach(pending::add)
                taken += next
                size += next.size
                frames += next.frames
            }
            queued.poll()
        }
    }

    private suspend fun sent(buffer: Buffer, taken: List<Submission>): Outcome<Unit, ClientFailure> {
        val current = failure()
        if (current != null) {
            taken.forEach { submission -> refuse(submission, current) }
            return Outcome.Failure(current)
        }
        val attempt = attempted { withTimeoutOrNull(deadline) { channel.write(buffer) } ?: TransportWrite.Failed(LATE) }
        return when (val written = attempt.getOrElse { TransportWrite.Failed(THROWN) }) {
            TransportWrite.Written -> Outcome.Success(Unit)
            is TransportWrite.Failed -> Outcome.Failure(broken(written))
        }
    }

    private fun refuse(submission: Submission, current: ClientFailure) {
        submission.entries.forEach { entry ->
            pending.remove(entry)
            entry.complete(Outcome.Failure(current))
        }
    }

    private companion object {
        private const val THROWN: String = "the transport failed while it wrote"
        private const val LATE: String = "the transport did not finish a write in time"
        private const val MAX_BATCH_BYTES: Long = 16L * 1_024
        private const val MAX_BATCH_FRAMES: Int = 1_024
    }
}
