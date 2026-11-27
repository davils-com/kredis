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

package com.davils.kredis.sentinel.fixture

import com.davils.konnect.core.port.Port
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.fixture.server.RedisContainer
import com.davils.kredis.fixture.server.RedisServer
import com.davils.kredis.fixture.server.SentinelServers
import com.davils.kredis.sentinel.Sentinel
import com.davils.kredis.sentinel.SentinelBuilder
import com.davils.kredis.sentinel.sentinel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope

internal suspend fun <T> withSentinel(
    servers: SentinelServers,
    configure: SentinelBuilder.() -> Unit = {},
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    block: suspend (Sentinel) -> T,
): T = coroutineScope {
    val built = sentinel(this, dispatcher) {
        val first = servers.sentinels.values.first()
        sentinel(first.host, first.port)
        node { tls { isDisabled = true } }
        sentinelNode { tls { isDisabled = true } }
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

internal fun RedisServer.address(): ServerAddress = ServerAddress(Host.parse(host), port)
