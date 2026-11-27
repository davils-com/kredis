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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.set
import com.davils.kredis.core.fixture.value
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.pki.TestPki
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope

private const val TRUST_STORE: String = "javax.net.ssl.trustStore"

class SecuredIntegrationTest : FunSpec({
    context("a server behind TLS 1.3").config(enabledIf = { Docker.isAvailable }) {
        test("authenticates with a client certificate and an ACL user") {
            coroutineScope {
                val client = TestClients.secured(this, Servers.secured())
                client.connect().value().protocol shouldBe Protocol.Resp3
                client.execute(set(key = "s", value = "1")).value()
                client.execute(get("s")).value() shouldBe "1"
                client.close()
            }
        }

        test("refuses a wrong password with its code") {
            coroutineScope {
                val client = TestClients.secured(this, Servers.secured()) {
                    credentials(Servers.USER, SecretText.of("wrong"))
                }
                client.connect().failsWith<ClientFailure.Server>().code shouldBe ErrorCode.WrongPassword
                client.close()
            }
        }

        test("refuses a server whose certificate it does not trust") {
            coroutineScope {
                val stranger = TestPki.create()
                val client = TestClients.secured(this, Servers.secured(), context = stranger.context())
                client.connect().failsWith<ClientFailure.Tls>()
                client.close()
            }
        }

        test("refuses a server whose name does not match its certificate") {
            coroutineScope {
                val server = Servers.secured()
                val pki = TestPki.shared()
                val client = TestClients.secured(
                    scope = this,
                    server = server,
                    context = pki.context(),
                    serverName = "elsewhere.example",
                )
                client.connect().failsWith<ClientFailure.Tls>()
                client.close()
            }
        }

        @Suppress("ForbiddenMethodCall")
        test("ignores the trust store the system properties of the JDK name") {
            val previous = System.getProperty(TRUST_STORE)
            System.setProperty(TRUST_STORE, "/does/not/exist.p12")
            try {
                coroutineScope {
                    val client = TestClients.secured(this, Servers.secured())
                    client.execute(get("absent")).value() shouldBe null
                    client.close()
                }
            } finally {
                previous?.let { value -> System.setProperty(TRUST_STORE, value) } ?: System.clearProperty(TRUST_STORE)
            }
        }

        test("cannot speak in plain text to the TLS port") {
            coroutineScope {
                val server = Servers.secured()
                val client = TestClients.plain(this, server) { resilience { attempts = 1 } }
                client.connect().shouldBeFailure()
                client.close()
            }
        }
    }
})

private fun Outcome<*, ClientFailure>.shouldBeFailure() {
    (this is Outcome.Failure) shouldBe true
}
