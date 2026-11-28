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

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.entries
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.fixture.value
import com.davils.kredis.core.internal.telemetry.Meters
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.core.tracking.TrackingMode
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
private const val SETINFO: String = "SETINFO"
private const val SELECT: String = "SELECT"
private const val TRACKING: String = "TRACKING"
private const val VERSION: String = "8.2.0"
private const val READONLY: String = "READONLY"
private const val WRONG_PASSWORD: String = "WRONGPASS invalid username-password pair"
private const val VAULT_DOWN: String = "vault down"
private val readOnly: Command<Unit> = command(READONLY, Decoders.ok, Safety.Idempotent)
private const val NO_EVICT: String = "NO-EVICT"
private const val ON: String = "ON"
private const val CONNECTIONS: Int = 3
private val noEvict: Command<Unit> =
    command(name = CLIENT, decoder = Decoders.ok, safety = Safety.Idempotent, subcommand = NO_EVICT) { token(ON) }

@OptIn(ExperimentalAtomicApi::class, ExperimentalCoroutinesApi::class, DavilsInternal::class)
class HandshakeTest : FunSpec({
    context("greeting").config(coroutineTestScope = true) {
        test("asks for RESP3, names the client and the library and selects the database") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) {
                name = "orders"
                endpoint { database = 2 }
            }
            client.connect() shouldBe Outcome.Success(
                ServerInfo(version = VERSION, mode = "standalone", role = "master", protocol = Protocol.Resp3),
            )
            server.commands shouldBe listOf(
                listOf(HELLO, "3", SETNAME, "orders"),
                listOf(CLIENT, SETINFO, "LIB-NAME", "kredis"),
                listOf(SELECT, "2"),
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
                listOf(error(WRONG_PASSWORD)).takeIf { command.first() == HELLO }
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
                credentials = CredentialsProvider { throw IllegalStateException(VAULT_DOWN) }
            }
            client.connect().failsWith<ClientFailure.Connection>().phase shouldBe Phase.Handshake
        }

        test("ignores a server that does not know CLIENT SETINFO") {
            val server = ScriptedServer { command ->
                listOf(error("ERR unknown subcommand 'SETINFO'")).takeIf { command.getOrNull(1) == SETINFO }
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
            server.commands.count { command -> command.getOrNull(1) == TRACKING } shouldBe 2
            server.commands shouldContain listOf(CLIENT, TRACKING, "ON", "BCAST", "PREFIX", "user:", "NOLOOP")
        }

        test("reports a database the server refuses") {
            val server = ScriptedServer { command ->
                listOf(error("ERR DB index is out of range")).takeIf { command.first() == SELECT }
            }
            val client = clientOf(ScriptedTransport(server)) { endpoint { database = 99 } }
            client.execute(get("a")).failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Generic
        }

        test("falls back to RESP2 when the server does not speak RESP3") {
            val server = ScriptedServer { command ->
                listOf(error("NOPROTO unsupported protocol version")).takeIf { command.first() == HELLO }
            }
            val client = clientOf(ScriptedTransport(server))
            client.connect().value()?.protocol shouldBe Protocol.Resp2
            server.commands shouldContain listOf(CLIENT, SETNAME, "redis")
        }

        test("describes a server whose greeting is no map, or a map of statuses, by what it can read") {
            val listing = ScriptedServer { command -> listOf(integer(3)).takeIf { command.first() == HELLO } }
            clientOf(ScriptedTransport(listing)).connect() shouldBe Outcome.Success(
                ServerInfo(
                    version = ServerInfo.UNKNOWN,
                    mode = ServerInfo.UNKNOWN,
                    role = ServerInfo.UNKNOWN,
                    protocol = Protocol.Resp3,
                ),
            )
            val statuses = ScriptedServer { command ->
                val greeting = entries(
                    Reply.Status("version") to Reply.Status(VERSION),
                    Reply.Status("mode") to integer(1),
                )
                listOf(greeting).takeIf { command.first() == HELLO }
            }
            clientOf(ScriptedTransport(statuses)).connect() shouldBe Outcome.Success(
                ServerInfo(
                    version = VERSION,
                    mode = ServerInfo.UNKNOWN,
                    role = ServerInfo.UNKNOWN,
                    protocol = Protocol.Resp3,
                ),
            )
        }

        test("keeps fields of the greeting up to their limit and reports longer ones as unknown") {
            val longest = "8".repeat(ServerInfo.MAX_FIELD_LENGTH)
            val greeting = entries(
                bulk("version") to bulk(longest),
                bulk("mode") to bulk("s".repeat(ServerInfo.MAX_FIELD_LENGTH + 1)),
                bulk("role") to Reply.Status("r".repeat(ServerInfo.MAX_FIELD_LENGTH + 1)),
            )
            val server = ScriptedServer { command -> listOf(greeting).takeIf { command.first() == HELLO } }
            clientOf(ScriptedTransport(server)).connect() shouldBe Outcome.Success(
                ServerInfo(
                    version = longest,
                    mode = ServerInfo.UNKNOWN,
                    role = ServerInfo.UNKNOWN,
                    protocol = Protocol.Resp3,
                ),
            )
        }

        test("stops a RESP2 handshake at refused credentials") {
            val server = ScriptedServer { command ->
                listOf(error(WRONG_PASSWORD)).takeIf { command.first() == "AUTH" }
            }
            val client = clientOf(ScriptedTransport(server)) {
                protocol = Protocol.Resp2
                resilience { attempts = 1 }
                isPlaintextCredentialsAllowed = true
                credentials("app", SecretText.of(PASSWORD))
            }
            client.connect().failsWith<ClientFailure.Server>().code shouldBe ErrorCode.WrongPassword
            server.names shouldBe listOf("AUTH")
        }

        test("reports a RESP2 server that refuses the name of the client") {
            val server = ScriptedServer { command ->
                listOf(error("ERR invalid name")).takeIf { command.getOrNull(1) == SETNAME }
            }
            val client = clientOf(ScriptedTransport(server)) {
                protocol = Protocol.Resp2
                resilience { attempts = 1 }
            }
            client.connect().failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Generic
        }

        test("fails when the connection breaks while it names the library") {
            val server = ScriptedServer(refused = { command -> command.getOrNull(1) == SETINFO })
            val client = clientOf(ScriptedTransport(server)) { resilience { attempts = 1 } }
            client.connect().failsWith<ClientFailure.Connection>().phase shouldBe Phase.Write
        }

        test("fails when the connection breaks while it selects the database") {
            val server = ScriptedServer(refused = { command -> command.first() == SELECT })
            val client = clientOf(ScriptedTransport(server)) {
                resilience { attempts = 1 }
                endpoint { database = 1 }
            }
            client.connect().failsWith<ClientFailure.Connection>().phase shouldBe Phase.Write
        }

        test("switches on tracking only on the shared connections") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) { tracking { isEnabled = true } }
            client.exclusive { 1 } shouldBe Outcome.Success(1)
            server.commands.count { command -> command.getOrNull(1) == TRACKING } shouldBe 0
            client.connect()
            server.commands.count { command -> command.getOrNull(1) == TRACKING } shouldBe 1
        }

        test("keeps a running connection when fresh credentials cannot be fetched") {
            val server = ScriptedServer()
            val transport = ScriptedTransport(server)
            val issued = AtomicInt(0)
            val client = clientOf(transport) {
                isPlaintextCredentialsAllowed = true
                reauthentication = 1.minutes
                credentials = CredentialsProvider {
                    check(issued.incrementAndFetch() == 1) { VAULT_DOWN }
                    Credentials("app", SecretText.of(PASSWORD))
                }
            }
            client.connect()
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            server.names.count { name -> name == "AUTH" } shouldBe 0
            transport.channels.single().isClosed shouldBe false
        }

        test("reports a refused reauthentication and keeps the connection with its identity") {
            val issued = AtomicInt(0)
            val server = ScriptedServer { command ->
                val isRefused = command.first() == "AUTH" && command.last() == "token-2"
                listOf(error(WRONG_PASSWORD)).takeIf { isRefused }
            }
            val transport = ScriptedTransport(server)
            val registry = meterRegistry()
            val bus = testEventBus(backgroundScope)
            val topic = bus.declare(ClientEvent.TOPIC).getOrThrow()
            val seen = mutableListOf<ClientEvent>()
            backgroundScope.launch { topic.events().collect { envelope -> seen += envelope.payload } }
            testScheduler.runCurrent()
            val client = clientOf(transport, isTimed = false) {
                isPlaintextCredentialsAllowed = true
                reauthentication = 1.minutes
                credentials = CredentialsProvider {
                    Credentials("app", SecretText.of("token-${issued.incrementAndFetch()}"))
                }
                telemetry {
                    meters = registry
                    events = bus
                    timeSource = testScheduler.timeSource
                }
            }
            client.connect()
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            testScheduler.runCurrent()
            val failed = seen.filterIsInstance<ClientEvent.ReauthenticationFailed>().single()
            failed.failure.shouldBeInstanceOf<ClientFailure.Server>().code shouldBe ErrorCode.WrongPassword
            failed.connection shouldBe 1L
            seen.filterIsInstance<ClientEvent.Reauthenticated>().single().connections shouldBe 0
            val families = registry.snapshot().families
            val counted = families.single { family -> family.descriptor.name.value == Meters.REAUTHENTICATIONS_FAILED }
            val point = counted.points.single()
            point.shouldBeInstanceOf<SumPoint>().value shouldBe 1.0
            transport.channels.single().isClosed shouldBe false
            client.execute(get("a")).shouldBeInstanceOf<Outcome.Success<String?>>()
            transport.channels.size shouldBe 1
        }

        test("reports credentials it could not fetch for a running connection") {
            val issued = AtomicInt(0)
            val bus = testEventBus(backgroundScope)
            val topic = bus.declare(ClientEvent.TOPIC).getOrThrow()
            val seen = mutableListOf<ClientEvent>()
            backgroundScope.launch { topic.events().collect { envelope -> seen += envelope.payload } }
            testScheduler.runCurrent()
            val client = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false) {
                isPlaintextCredentialsAllowed = true
                reauthentication = 1.minutes
                credentials = CredentialsProvider {
                    check(issued.incrementAndFetch() == 1) { VAULT_DOWN }
                    Credentials("app", SecretText.of(PASSWORD))
                }
                telemetry {
                    events = bus
                    timeSource = testScheduler.timeSource
                }
            }
            client.connect()
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            testScheduler.runCurrent()
            val failed = seen.filterIsInstance<ClientEvent.ReauthenticationFailed>().single()
            failed.failure.shouldBeInstanceOf<ClientFailure.Connection>().phase shouldBe Phase.Handshake
        }

        test("sends no AUTH when it reauthenticates without credentials") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) { reauthentication = 1.minutes }
            client.connect()
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            server.names.count { name -> name == "AUTH" } shouldBe 0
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

    context("the setup of the connections").config(coroutineTestScope = true) {
        test("runs after the handshake, in order, on every connection the client opens") {
            val server = ScriptedServer()
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                endpoint { database = 1 }
                connection {
                    setup(readOnly)
                    setup(noEvict)
                }
            }
            client.connect()
            client.exclusive { 1 } shouldBe Outcome.Success(1)
            val dedicated = client.dedicated().value()
            dedicated?.close()
            server.commands.take(CONNECTIONS + 2) shouldBe listOf(
                listOf(HELLO, "3", SETNAME, ClientBuilder.DEFAULT_NAME),
                listOf(CLIENT, SETINFO, "LIB-NAME", "kredis"),
                listOf(SELECT, "1"),
                listOf(READONLY),
                listOf(CLIENT, NO_EVICT, ON),
            )
            server.commands.count { command -> command == listOf(READONLY) } shouldBe CONNECTIONS
            transport.channels.size shouldBe CONNECTIONS
        }

        test("runs again on a connection that replaces a broken one") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) {
                resilience { attempts = 1 }
                connection { setup(readOnly) }
            }
            client.connect()
            server.isWriteFailing = true
            client.execute(get("a")).failsWith<ClientFailure.Connection>()
            server.isWriteFailing = false
            client.execute(get("a")).shouldBeInstanceOf<Outcome.Success<String?>>()
            server.commands.count { command -> command == listOf(READONLY) } shouldBe 2
        }

        test("follows the setup a module of Kredis adds to the one of the connections") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server)) {
                connection { setup(noEvict) }
                setup(readOnly)
            }
            client.connect()
            server.commands.takeLast(2) shouldBe listOf(listOf(CLIENT, NO_EVICT, ON), listOf(READONLY))
        }

        test("fails opening the connection with the failure of a command and closes it") {
            val server = ScriptedServer { command ->
                listOf(error("ERR This instance has cluster support disabled")).takeIf { command.first() == READONLY }
            }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                resilience { attempts = 1 }
                connection { setup(readOnly) }
            }
            client.connect().failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Generic
            client.execute(get("a")).failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Generic
            server.names.count { name -> name == "GET" } shouldBe 0
            transport.channels.all { channel -> channel.isClosed } shouldBe true
        }

        test("fails opening the connection when a reply does not decode") {
            val server = ScriptedServer { command -> listOf(integer(1)).takeIf { command.first() == READONLY } }
            val client = clientOf(ScriptedTransport(server)) {
                resilience { attempts = 1 }
                connection { setup(readOnly) }
            }
            client.connect().failsWith<ClientFailure.Decode>().command shouldBe READONLY
        }
    }
})
