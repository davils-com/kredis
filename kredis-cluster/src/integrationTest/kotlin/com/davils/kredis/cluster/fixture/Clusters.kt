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

package com.davils.kredis.cluster.fixture

import com.davils.konnect.core.port.Port
import com.davils.kredis.cluster.Cluster
import com.davils.kredis.cluster.ClusterBuilder
import com.davils.kredis.cluster.Slots
import com.davils.kredis.cluster.cluster
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Shard
import com.davils.kredis.core.command.Key
import com.davils.kredis.fixture.server.ClusterServers
import com.davils.kredis.fixture.server.RedisContainer
import com.davils.kredis.fixture.server.RedisServer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope

internal suspend fun <T> withCluster(
    servers: ClusterServers,
    configure: ClusterBuilder.() -> Unit = {},
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    block: suspend (Cluster) -> T,
): T = coroutineScope {
    val built = cluster(this, dispatcher) {
        val seed = servers.seed
        seed(seed.host, seed.port)
        node { tls { isDisabled = true } }
        addressMap {
            servers.nodes.forEach { (alias, server) ->
                from(alias, Port(RedisContainer.PORT)).to(server.host, server.port)
            }
        }
        configure()
    }
    try {
        block(built)
    } finally {
        built.close()
    }
}

internal fun ClusterServers.serverOf(alias: String): RedisServer = nodes.getValue(alias)

internal fun Cluster.shardOf(key: String): Shard {
    val slot = Slots.of(Key.of(key))
    val shards = topology.value.shards
    return shards.first { shard -> shard.slots.any { range -> slot in range } }
}

internal fun Shard.aliasOf(): String = primary.aliasOf()

internal fun Node.aliasOf(): String {
    val host = announced.host
    return host.toString()
}
