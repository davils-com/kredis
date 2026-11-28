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
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.resume

@OptIn(ExperimentalAtomicApi::class)
internal class PendingReply(val expectation: Expectation? = null) {
    private val orphaned = AtomicBoolean(false)

    private val delivered = CompletableDeferred<Outcome<Reply, ClientFailure>>()

    val isOrphaned: Boolean get() = orphaned.load()

    fun complete(result: Outcome<Reply, ClientFailure>) {
        delivered.complete(result)
    }

    fun abandon() {
        if (delivered.isCompleted) return
        orphaned.store(true)
    }

    suspend fun await(): Outcome<Reply, ClientFailure> = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { orphaned.store(true) }
        delivered.invokeOnCompletion { continuation.resume(deliveredValue()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun deliveredValue(): Outcome<Reply, ClientFailure> = delivered.getCompleted()
}
