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
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.value
import com.davils.kredis.core.tracking.TrackingMode
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.io.bytestring.encodeToByteString
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val PASSWORD: String = "s3cret"
private const val HELLO: String = "HELLO"
private const val CLIENT: String = "CLIENT"
private const val SETNAME: String = "SETNAME"

@OptIn(ExperimentalAtomicApi::class, ExperimentalCoroutinesApi::class)
class HandshakeTest : FunSpec({
    context("greeting").config(coroutineTestScope = true) {
        test("asks for RESP3, names the client and the library and selects the database") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) {
                name = "orders"
                endpoint { database = 2 }
            }
            client.connect() shouldBe Outcome.Success(
                ServerInfo(version = "8.2.0", mode = "standalone", role = "master", protocol = Protocol.Resp3),
            )
            server.commands shouldBe listOf(
                listOf(HELLO, "3", SETNAME, "orders"),
                listOf(CLIENT, "SETINFO", "LIB-NAME", "kredis"),
                listOf("SELECT", "2"),
            )
        }

        test("authenticates with the credentials of the provider") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) {
                isPlaintextCredentialsAllowed = true
                credentials("app", SecretText.of(PASSWORD))
                connection { clientName = "conn-name" }
            }
            client.connect()
            server.commands.first() shouldBe listOf(HELLO, "3", "AUTH", "app", PASSWORD, SETNAME, "conn-name")
        }

        test("falls back to RESP2 when the server does not know HELLO") {
            val server = ScriptedServer { command ->
                listOf(error("ERR unknown command 'HELLO'")).takeIf { command.first() == HELLO }
            }
            val client = clientOf(ScriptedTransport(server)) {
                isPlaintextCredentialsAllowed = true
                credentials(null, SecretText.of(PASSWORD))
            }
            client.connect().value()?.protocol shouldBe Protocol.Resp2
            server.commands shouldContain listOf("AUTH", "default", PASSWORD)
            server.commands shouldContain listOf(CLIENT, SETNAME, "redis")
        }

        test("speaks RESP2 when it is asked to") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) { protocol = Protocol.Resp2 }
            client
                .connect()
                .value()
                ?.version shouldBe ServerInfo.UNKNOWN
            server.names.first() shouldBe CLIENT
        }

        test("reports refused credentials without trying them again") {
            val server = ScriptedServer { command ->
                listOf(error("WRONGPASS invalid username-password pair")).takeIf { command.first() == HELLO }
            }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                isPlaintextCredentialsAllowed = true
                credentials("app", SecretText.of(PASSWORD))
            }
            client.connect().failsWith<ClientFailure.Server>().code shouldBe ErrorCode.WrongPassword
            transport.requests.size shouldBe 1
        }

        test("fails the connection when the provider of credentials fails") {
            val client = clientOf(ScriptedTransport(ScriptedServer())) {
                isPlaintextCredentialsAllowed = true
                credentials = CredentialsProvider { throw IllegalStateException("vault down") }
            }
            client.connect().failsWith<ClientFailure.Connection>().phase shouldBe Phase.Handshake
        }

        test("ignores a server that does not know CLIENT SETINFO") {
            val server = ScriptedServer { command ->
                listOf(error("ERR unknown subcommand 'SETINFO'")).takeIf { command.getOrNull(1) == "SETINFO" }
            }
            val tolerant = clientOf(ScriptedTransport(server))
            tolerant.connect().shouldBeInstanceOf<Outcome.Success<ServerInfo>>()
        }

        test("switches on client tracking on every multiplexed connection") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) {
                connection { multiplexing = 2 }
                tracking {
                    isEnabled = true
                    mode = TrackingMode.Broadcast
                    isNoLoop = true
                    prefix("user:".encodeToByteString())
                }
            }
            client.connect()
            server.commands.count { command -> command.getOrNull(1) == "TRACKING" } shouldBe 2
            server.commands shouldContain listOf(CLIENT, "TRACKING", "ON", "BCAST", "PREFIX", "user:", "NOLOOP")
        }

        test("reports a database the server refuses") {
            val server = ScriptedServer { command ->
                listOf(error("ERR DB index is out of range")).takeIf { command.first() == "SELECT" }
            }
            val client = clientOf(ScriptedTransport(server)) { endpoint { database = 99 } }
            client.execute(get("a")).failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Generic
        }

        test("authenticates running connections again with fresh credentials") {
            val server = ScriptedServer()
            val issued = AtomicInt(0)
            val client = clientOf(ScriptedTransport(server)) {
                isPlaintextCredentialsAllowed = true
                reauthentication = 1.minutes
                credentials = CredentialsProvider {
                    Credentials("app", SecretText.of("token-${issued.incrementAndFetch()}"))
                }
            }
            client.connect()
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            server.commands shouldContain listOf("AUTH", "app", "token-2")
        }
    }
})
