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

package com.davils.kredis.cluster.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.internal.Peer
import com.davils.kredis.cluster.internal.TransactionScope
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.failure.ClientFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class DrainingPeer(override val address: ServerAddress, override val client: Client) : Peer {
    private val closings = AtomicInt(0)

    val idle: CompletableDeferred<Unit> = CompletableDeferred()

    val closes: Int get() = closings.load()

    override val isTls: Boolean get() = false

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = Outcome.Failure(CLOSED)

    override suspend fun <R> asking(command: Command<R>): Outcome<R, ClientFailure> = Outcome.Failure(CLOSED)

    override suspend fun <R> read(command: Command<R>): Outcome<R, ClientFailure> = Outcome.Failure(CLOSED)

    override suspend fun pipeline(entries: List<Queued<*>>): Outcome<Unit, ClientFailure> = Outcome.Failure(CLOSED)

    override suspend fun <R> transaction(block: suspend (TransactionScope) -> R): Outcome<R, ClientFailure> =
        Outcome.Failure(CLOSED)

    override suspend fun <R> exclusive(block: suspend (BlockingCommands) -> R): Outcome<R, ClientFailure> =
        Outcome.Failure(CLOSED)

    override suspend fun drain(timeout: Duration): Boolean = withTimeoutOrNull(timeout) { idle.await() } != null

    override fun close() {
        closings.incrementAndFetch()
    }

    private companion object {
        val CLOSED: ClientFailure = ClientFailure.Closed
    }
}
