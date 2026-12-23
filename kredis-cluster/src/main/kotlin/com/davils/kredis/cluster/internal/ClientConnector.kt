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
import com.davils.kredis.cluster.ClusterConfiguration
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.redis
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Decoders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@Suppress("MissingUseCall")
internal class ClientConnector(
    private val configuration: ClusterConfiguration,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) : PeerConnector {
    private val created = AtomicInt(0)

    override fun connect(address: ServerAddress): Peer {
        val index = created.incrementAndFetch()
        val client = clientOf(address = address, name = "${configuration.name}.node$index", isReadOnly = false)
        return ClientPeer(address = address, client = client, replica = replicaOf(address, index) ?: client)
    }

    private fun replicaOf(address: ServerAddress, index: Int): Client? {
        if (configuration.readFrom == ReadFrom.Primary) return null
        return clientOf(address = address, name = "${configuration.name}.replica$index", isReadOnly = true)
    }

    private fun clientOf(address: ServerAddress, name: String, isReadOnly: Boolean): Client {
        val template = configuration.node
        return redis(scope, dispatcher) {
            logger = configuration.logger
            failures = configuration.failures
            template()
            this.name = name
            endpoint {
                host = address.host.toString()
                port = address.port
            }
            if (isReadOnly) setup(READONLY)
        }
    }

    private companion object {
        private val READONLY: Command<Unit> = command("READONLY", Decoders.ok, Safety.Idempotent)
    }
}
