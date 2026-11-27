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

package com.davils.kredis.fixture.client

import com.davils.kredis.core.Client
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.redis
import com.davils.kredis.fixture.pki.TestPki
import com.davils.kredis.fixture.server.RedisServer
import com.davils.kredis.fixture.server.Servers
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

public object TestClients {
    public fun plain(
        scope: CoroutineScope,
        server: RedisServer,
        database: Int = Servers.database(),
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        configure: ClientBuilder.() -> Unit = {},
    ): Client = redis(scope, dispatcher) {
        endpoint {
            host = server.host
            port = server.port
            this.database = database
        }
        tls { isDisabled = true }
        configure()
    }

    public suspend fun secured(
        scope: CoroutineScope,
        server: RedisServer,
        context: TlsContext? = null,
        serverName: String? = null,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        configure: ClientBuilder.() -> Unit = {},
    ): Client {
        val pki = TestPki.shared()
        val chosen = context ?: pki.context(pki.client(Servers.USER))
        return redis(scope, dispatcher) {
            endpoint {
                host = TestPki.HOST
                port = server.port
            }
            tls {
                this.context = chosen
                this.serverName = serverName
            }
            credentials(Servers.USER, SecretText.of(Servers.PASSWORD))
            configure()
        }
    }
}
