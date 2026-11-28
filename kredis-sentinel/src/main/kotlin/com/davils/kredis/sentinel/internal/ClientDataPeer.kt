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

package com.davils.kredis.sentinel.internal

import com.davils.kollect.core.health.Health
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Exclusive
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.execution.Transaction
import com.davils.kredis.core.failure.ClientFailure

internal class ClientDataPeer(
    override val primary: ServerAddress,
    override val replicas: List<ServerAddress>,
    override val client: Client,
) : DataPeer {
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = client.execute(command)

    override suspend fun <T> pipeline(block: Pipeline.() -> T): Outcome<T, ClientFailure> = client.pipeline(block)

    override suspend fun <R> transaction(block: suspend Transaction.() -> R): Outcome<R, ClientFailure> =
        client.transaction(block)

    override suspend fun <R> exclusive(block: suspend Exclusive.() -> R): Outcome<R, ClientFailure> =
        client.exclusive(block)

    override suspend fun check(): Health = client.check()

    override suspend fun retire() {
        val connection = client.configuration.connection
        try {
            client.drain(connection.commandTimeout)
        } finally {
            client.close()
        }
    }

    override fun close() {
        client.close()
    }
}
