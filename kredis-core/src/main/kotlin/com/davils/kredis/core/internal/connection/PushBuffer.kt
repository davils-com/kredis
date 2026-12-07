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

import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.minusAssign
import kotlin.concurrent.atomics.plusAssign

@OptIn(ExperimentalAtomicApi::class)
internal class PushBuffer(capacity: Int, private val maxBytes: Long, private val dropped: () -> Unit) {
    private val channel = Channel<SizedPush>(
        capacity = capacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
        onUndeliveredElement = ::undelivered,
    )

    private val buffered = AtomicLong(0L)

    val bytes: Long get() = buffered.load()

    val pushes: Flow<Reply.Push> = flow {
        for (sized in channel) emit(taken(sized))
    }

    fun offer(push: Reply.Push, size: Long) {
        if (size > maxBytes) return dropped()
        madeRoom(size)
        buffered += size
        channel.trySend(SizedPush(push, size))
    }

    fun close() {
        channel.close()
    }

    private fun madeRoom(size: Long) {
        while (buffered.load() + size > maxBytes) {
            val oldest = channel.tryReceive().getOrNull() ?: return
            undelivered(oldest)
        }
    }

    private fun taken(sized: SizedPush): Reply.Push {
        buffered -= sized.size
        return sized.push
    }

    private fun undelivered(sized: SizedPush) {
        taken(sized)
        dropped()
    }
}
