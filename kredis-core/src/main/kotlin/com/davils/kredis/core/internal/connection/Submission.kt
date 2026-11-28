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
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.protocol.RespWriter
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.Buffer
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class Submission(frames: List<Frame>, isAnswered: Boolean, isExpecting: Boolean = false) {
    private val bytes: Buffer = RespWriter.writeAll(frames)

    private val state = AtomicInt(WAITING)

    private val delivery = CompletableDeferred<Outcome<Unit, ClientFailure>>()

    val size: Long = bytes.size

    val frames: Int = frames.size

    val entries: List<PendingReply> = entriesOf(frames = frames, isAnswered = isAnswered, isExpecting = isExpecting)

    val isAbandoned: Boolean get() = state.load() == TAKEN && entries.any(PendingReply::isOrphaned)

    fun take(): Boolean = state.compareAndSet(expectedValue = WAITING, newValue = TAKEN)

    fun moveTo(batch: Buffer) {
        batch.write(bytes, size)
    }

    fun settle(outcome: Outcome<Unit, ClientFailure>) {
        delivery.complete(outcome)
    }

    suspend fun written(): Outcome<Unit, ClientFailure> = try {
        delivery.await()
    } finally {
        withdraw()
    }

    suspend fun replies(): List<Outcome<Reply, ClientFailure>> = try {
        entries.map { entry -> entry.await() }
    } finally {
        withdraw()
    }

    private fun withdraw() {
        if (state.compareAndSet(expectedValue = WAITING, newValue = WITHDRAWN)) return bytes.clear()
        entries.forEach(PendingReply::abandon)
    }

    private companion object {
        private const val WAITING: Int = 0
        private const val TAKEN: Int = 1
        private const val WITHDRAWN: Int = 2

        private fun entriesOf(frames: List<Frame>, isAnswered: Boolean, isExpecting: Boolean): List<PendingReply> {
            if (isAnswered) return List(frames.size) { PendingReply() }
            val expected = frames.takeIf { isExpecting }.orEmpty()
            return expected.mapNotNull(Expectation::of).map(::PendingReply)
        }
    }
}
