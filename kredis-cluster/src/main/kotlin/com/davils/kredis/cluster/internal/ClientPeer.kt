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
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.cluster.execution.Batched
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration

internal class ClientPeer(
    override val address: ServerAddress,
    override val client: Client,
    private val replica: Client,
) : Peer {
    override val isTls: Boolean = isTlsOf(client)

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = client.execute(command)

    override suspend fun <R> asking(command: Command<R>): Outcome<R, ClientFailure> {
        val asked = client.exclusive { execute(ASKING).flatMap { execute(command) } }
        return asked.flatMap { result -> result }
    }

    override suspend fun <R> read(command: Command<R>): Outcome<R, ClientFailure> = replica.execute(command)

    override suspend fun pipeline(entries: List<Batched<*>>): Outcome<Unit, ClientFailure> {
        var settlers: List<() -> Unit> = emptyList()
        val sent = client.pipeline { settlers = entries.map { entry -> entry.queuedIn(this) } }
        settlers.forEach { settle -> settle() }
        return sent
    }

    override suspend fun <R> transaction(block: suspend (TransactionScope) -> R): Outcome<R, ClientFailure> =
        client.transaction { block(CoreTransaction(this)) }

    override suspend fun <R> exclusive(block: suspend (BlockingCommands) -> R): Outcome<R, ClientFailure> =
        client.exclusive { block(this) }

    override suspend fun drain(timeout: Duration): Boolean = coroutineScope {
        val clients = listOf(client, replica).distinct()
        val drains = clients.map { found -> async { found.drain(timeout) } }
        drains.awaitAll().all { isIdle -> isIdle }
    }

    override fun close() {
        replica.close()
        client.close()
    }

    private companion object {
        private val ASKING: Command<Unit> = command("ASKING", Decoders.ok, Safety.Idempotent)

        private fun isTlsOf(client: Client): Boolean {
            val tls = client.configuration.tls
            return tls.isEnabled
        }
    }
}
