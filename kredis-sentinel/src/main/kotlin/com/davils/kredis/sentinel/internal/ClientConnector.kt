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

package com.davils.kredis.sentinel.internal

import com.davils.kredis.core.Client
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.redis
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.pubsub.pubSub
import com.davils.kredis.sentinel.SentinelConfiguration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class ClientConnector(
    private val configuration: SentinelConfiguration,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) : PeerConnector {
    private val created = AtomicInt(0)

    @Suppress("MissingUseCall")
    override fun sentinel(address: ServerAddress): SentinelPeer {
        val client = clientOf(address, SENTINEL, configuration.sentinelNode) { }
        val notifications = pubSub(client, scope) {
            logger = client.configuration.logger
            failures = client.configuration.failures
        }
        return ClientSentinelPeer(address = address, client = client, pubSub = notifications)
    }

    @Suppress("MissingUseCall")
    override fun data(primary: ServerAddress, replicas: List<ServerAddress>): DataPeer {
        val serving = replicas
        val readFrom = configuration.readFrom.takeIf { serving.isNotEmpty() } ?: ReadFrom.Primary
        val client = clientOf(primary, PRIMARY, configuration.node) {
            replicas {
                this.readFrom = readFrom
                serving.forEach { address -> replica(address.host.toString(), address.port) }
            }
        }
        return ClientDataPeer(primary = primary, replicas = replicas, client = client)
    }

    @Suppress("MissingUseCall")
    override fun probe(address: ServerAddress): DataPeer {
        val client = clientOf(address, REPLICA, configuration.node) { }
        return ClientDataPeer(primary = address, replicas = emptyList(), client = client)
    }

    private fun clientOf(
        address: ServerAddress,
        role: String,
        template: ClientBuilder.() -> Unit,
        extra: ClientBuilder.() -> Unit,
    ): Client {
        val index = created.incrementAndFetch()
        return redis(scope, dispatcher) {
            logger = configuration.logger
            failures = configuration.failures
            template()
            name = "${configuration.name}.$role$index"
            endpoint {
                host = address.host.toString()
                port = address.port
            }
            extra()
        }
    }

    private companion object {
        private const val SENTINEL: String = "sentinel"
        private const val PRIMARY: String = "primary"
        private const val REPLICA: String = "replica"
    }
}
