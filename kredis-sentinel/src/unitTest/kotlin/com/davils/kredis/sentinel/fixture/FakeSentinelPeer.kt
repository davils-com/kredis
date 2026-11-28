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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.sentinel.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.pubsub.SubscriptionRefusedException
import com.davils.kredis.sentinel.internal.SentinelPeer
import com.davils.kredis.sentinel.internal.degraded
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class FakeSentinelPeer(override val address: ServerAddress, private val world: FakeWorld) : SentinelPeer {
    private val closed = AtomicBoolean(false)

    private val recorded = ConcurrentLinkedQueue<String>()

    val isClosed: Boolean get() = closed.load()

    val commands: List<String> get() = recorded.toList()

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        recorded += command.label
        if (world.isDown(address)) return Outcome.Failure(DOWN)
        return decoded(command, world.sentinelAnswer(address, command))
    }

    override fun switches(onRefused: (ClientFailure) -> Unit): Flow<String> {
        val refusal = world.subscriptionRefusal ?: return world.switches
        return flow<String> { throw SubscriptionRefusedException(refusal) }.degraded(onRefused)
    }

    override fun close() {
        closed.store(true)
    }
}
