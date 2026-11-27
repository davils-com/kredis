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

package com.davils.kredis.cluster.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.execution.Batched
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import kotlin.time.Duration

@Suppress("ComplexInterface")
internal interface Peer {
    val address: ServerAddress

    val client: Client

    val isTls: Boolean

    suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure>

    suspend fun <R> asking(command: Command<R>): Outcome<R, ClientFailure>

    suspend fun <R> read(command: Command<R>): Outcome<R, ClientFailure>

    suspend fun pipeline(entries: List<Batched<*>>): Outcome<Unit, ClientFailure>

    suspend fun <R> transaction(block: suspend (TransactionScope) -> R): Outcome<R, ClientFailure>

    suspend fun <R> exclusive(block: suspend (BlockingCommands) -> R): Outcome<R, ClientFailure>

    suspend fun drain(timeout: Duration): Boolean

    fun close()
}
