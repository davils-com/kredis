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

import com.davils.kollect.core.health.Health
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Exclusive
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.execution.Transaction
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.sentinel.internal.DataPeer
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal class FakeDataPeer(
    override val primary: ServerAddress,
    override val replicas: List<ServerAddress>,
    override val client: Client,
    private val world: FakeWorld,
) : DataPeer {
    private val closed = AtomicBoolean(false)

    private val retirement = AtomicBoolean(false)

    @Volatile
    var health: Health = Health.Up

    val isClosed: Boolean get() = closed.load()

    val isRetired: Boolean get() = retirement.load()

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        if (world.isDown(primary)) return Outcome.Failure(DOWN)
        return decoded(command, world.dataAnswer(primary, command))
    }

    override suspend fun <T> pipeline(block: Pipeline.() -> T): Outcome<T, ClientFailure> = unreachable()

    override suspend fun <R> transaction(block: suspend Transaction.() -> R): Outcome<R, ClientFailure> = unreachable()

    override suspend fun <R> exclusive(block: suspend Exclusive.() -> R): Outcome<R, ClientFailure> = unreachable()

    override suspend fun check(): Health = health

    override suspend fun retire() {
        retirement.store(true)
        close()
    }

    override fun close() {
        closed.store(true)
    }

    private fun unreachable(): Outcome<Nothing, ClientFailure> {
        val failure = DOWN.takeIf { world.isDown(primary) } ?: NOT_RUN
        return Outcome.Failure(failure)
    }

    companion object {
        val NOT_RUN: ClientFailure = ClientFailure.Timeout(limit = Duration.ZERO, phase = Phase.Admission)
    }
}
