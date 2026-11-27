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

package com.davils.kredis.core

import com.davils.konnect.core.port.Port
import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kredis.core.connection.Resolver
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.value
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope

private const val CLOSED_PORT: Int = 1

private fun plainClient(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    configure: ClientBuilder.() -> Unit,
): Client = redis(scope, dispatcher, configure)

class TransportIntegrationTest : FunSpec({
    context("the transport") {
        test("reports a host that does not resolve") {
            coroutineScope {
                val client = plainClient(this) {
                    tls { isDisabled = true }
                    endpoint { host = "nowhere.invalid" }
                    resilience { attempts = 1 }
                    connection { resolver = Resolver { emptyList() } }
                }
                client.connect().failsWith<ClientFailure.Connection>().phase shouldBe Phase.Connect
                client.close()
            }
        }

        test("reports a port nobody listens on") {
            coroutineScope {
                val client = plainClient(this) {
                    tls { isDisabled = true }
                    endpoint {
                        host = "127.0.0.1"
                        port = Port(CLOSED_PORT)
                    }
                    resilience { attempts = 1 }
                    telemetry { isDiagnosticsEnabled = true }
                }
                val failure = client.connect().failsWith<ClientFailure.Connection>()
                failure.phase shouldBe Phase.Connect
                (failure.diagnostic != null) shouldBe true
                client.close()
            }
        }

        test("tries every address a name resolves to").config(enabledIf = { Docker.isAvailable }) {
            coroutineScope {
                val server = Servers.plain
                val addresses = listOfNotNull(IpAddress.parseOrNull("192.0.2.1"), IpAddress.parseOrNull("127.0.0.1"))
                val client = plainClient(this) {
                    tls { isDisabled = true }
                    endpoint {
                        host = "redis.test"
                        port = server.port
                    }
                    connection {
                        resolver = Resolver { addresses }
                        connectTimeout = kotlin.time.Duration.parse("2s")
                    }
                }
                client.execute(get("a")).value() shouldBe null
                client.close()
            }
        }
    }
})
