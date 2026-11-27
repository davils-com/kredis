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

package com.davils.kredis.cluster.internal

import com.davils.kredis.cluster.ClusterConfiguration
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.redis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class ClientConnector(
    private val configuration: ClusterConfiguration,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) : PeerConnector {
    private val created = AtomicInt(0)

    @Suppress("MissingUseCall")
    override fun connect(address: ServerAddress): Peer {
        val index = created.incrementAndFetch()
        val template = configuration.node
        val client = redis(scope, dispatcher) {
            template()
            name = "${configuration.name}.node$index"
            endpoint {
                host = address.host.toString()
                port = address.port
            }
        }
        return ClientPeer(address, client)
    }
}
