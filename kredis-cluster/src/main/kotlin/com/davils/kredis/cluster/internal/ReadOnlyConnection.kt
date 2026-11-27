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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kredis.cluster.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.onFailure
import com.davils.kore.core.outcome.onSuccess
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.connection.DedicatedConnection
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.reply.Decoders
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal class ReadOnlyConnection(private val client: Client) : AutoCloseable {
    private val lock = Mutex()

    private val current = AtomicReference<DedicatedConnection?>(null)

    private val timeout: Duration = timeoutOf(client)

    suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = when (val opened = opened()) {
        is Outcome.Success -> timed(opened.value, command)
        is Outcome.Failure -> opened
    }

    override fun close() {
        current.exchange(null)?.close()
    }

    private suspend fun opened(): Outcome<DedicatedConnection, ClientFailure> = lock.withLock {
        val open = current.load()?.takeIf(DedicatedConnection::isOpen)
        open?.let { connection -> Outcome.Success(connection) } ?: fresh()
    }

    private suspend fun fresh(): Outcome<DedicatedConnection, ClientFailure> =
        client.dedicated().flatMap { connection -> switched(connection) }

    private suspend fun switched(connection: DedicatedConnection): Outcome<DedicatedConnection, ClientFailure> {
        val answered = timed(connection, READONLY).onFailure { connection.close() }
        return answered.map { connection }.onSuccess { opened -> current.exchange(opened)?.close() }
    }

    private suspend fun <R> timed(connection: DedicatedConnection, command: Command<R>): Outcome<R, ClientFailure> {
        val result = withTimeoutOrNull(timeout) { connection.execute(command) }
        if (result != null) return result
        connection.close()
        return Outcome.Failure(ClientFailure.Timeout(timeout, Phase.Reply))
    }

    private companion object {
        private val READONLY: Command<Unit> = command("READONLY", Decoders.ok, Safety.Idempotent)

        private fun timeoutOf(client: Client): Duration {
            val connection = client.configuration.connection
            return connection.commandTimeout
        }
    }
}
