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

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.Point
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.failure.RejectionKind
import com.davils.kredis.core.fixture.FixedGauges
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.configurationOf
import com.davils.kredis.core.fixture.elements
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.fixture.push
import com.davils.kredis.core.internal.telemetry.Meters
import com.davils.kredis.core.internal.telemetry.Telemetry
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.core.tracking.Invalidation
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val sampling: Duration = 6.seconds
private const val NODE: String = "node:1"
private const val INVALIDATE: String = "invalidate"
private val CRLF: String = charArrayOf('\r', '\n').concatToString()
private const val SHARED_LENT_DEDICATED: Double = 5.0
private const val SHARED_POOLED_DEDICATED: Double = 4.0

private fun MeterRegistry.total(name: String): Double {
    val families = snapshot().families
    val family = families.single { found -> found.descriptor.name.value == name }
    return family.points.sumOf(::valueOf)
}

private fun valueOf(point: Point): Double = (point as? SumPoint)?.value ?: (point as? GaugePoint)?.value ?: 0.0

private fun pushes(keys: List<String>): String = keys.joinToString(separator = "") { key ->
    ">2$CRLF\$10$CRLF$INVALIDATE$CRLF*1$CRLF\$${key.length}$CRLF$key$CRLF"
}

private const val PRIMARY: String = "localhost:6379"

@OptIn(ExperimentalCoroutinesApi::class, DavilsInternal::class)
class TelemetryTest : FunSpec({
    context("the telemetry of a client").config(coroutineTestScope = true) {
        test("registers every meter and publishes every event") {
            val registry = meterRegistry()
            val bus = testEventBus(backgroundScope)
            val topic = bus.declare(ClientEvent.TOPIC).getOrThrow()
            val seen = mutableListOf<ClientEvent>()
            backgroundScope.launch { topic.events().collect { envelope -> seen += envelope.payload } }
            testScheduler.runCurrent()
            val configuration = configurationOf(testScheduler.timeSource) {
                protocol = Protocol.Resp3
            }
            val telemetry = Telemetry(
                configurationOf(null) {
                    telemetry {
                        meters = registry
                        events = bus
                        timeSource = testScheduler.timeSource
                    }
                },
            )
            configuration.protocol shouldBe Protocol.Resp3
            val failure = ClientFailure.Connection(Phase.Reply)
            telemetry.gauges(FixedGauges)
            telemetry.traced("GET") { Outcome.Success(Unit) }
            telemetry.traced("GET") { Outcome.Failure(failure) }
            telemetry.traced("GET") { Outcome.Failure(ClientFailure.Rejected(RejectionKind.RateLimited)) }
            telemetry.traced("GET") { Outcome.Failure(ClientFailure.Closed) }
            telemetry.traced("PIPELINE", batch = 2) { Outcome.Success(Unit) }
            val cancelled = async { telemetry.traced<Unit>("GET") { awaitCancellation() } }
            yield()
            cancelled.cancel()
            telemetry.orphaned(1)
            telemetry.lost(NODE, 1, failure)
            telemetry.pushDropped(1)
            val info = ServerInfo(version = "8", mode = "standalone", role = "master", protocol = Protocol.Resp2)
            telemetry.opened(node = NODE, connection = 1, info = info, duration = 1.milliseconds)
            telemetry.failed(NODE, failure, 1.milliseconds)
            telemetry.lastOpenFailure shouldBe null
            telemetry.failed(PRIMARY, failure, 1.milliseconds)
            telemetry.lastOpenFailure shouldBe failure
            telemetry.reauthenticated(1)
            telemetry.reauthenticationFailed(NODE, 1, failure)
            telemetry.replica(NODE, isServing = false)
            telemetry.closed()
            testScheduler.runCurrent()
            val names = registry.snapshot().families.map { family -> family.descriptor.name.value }
            names shouldContainAll listOf(
                Meters.COMMANDS,
                Meters.DURATION,
                Meters.CONNECT,
                Meters.LOST,
                Meters.ORPHANED,
                Meters.DROPPED,
                Meters.REAUTHENTICATIONS_FAILED,
                Meters.CONNECTIONS,
            )
            seen.map { event -> event::class.simpleName } shouldContainAll listOf(
                "ReplyOrphaned",
                "ConnectionLost",
                "Connected",
                "ConnectFailed",
                "Reauthenticated",
                "ReauthenticationFailed",
                "ReplicaChanged",
                "Closed",
            )
            seen.filterIsInstance<ClientEvent.Connected>().single().isDowngraded shouldBe true
        }
    }

    context("the telemetry of a running client").config(coroutineTestScope = true) {
        test("counts the connections it holds, lends and dedicates") {
            val registry = meterRegistry()
            val client = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false) {
                connection { multiplexing = 2 }
                telemetry {
                    meters = registry
                    timeSource = testScheduler.timeSource
                }
            }
            client.connect()
            client.dedicated()
            val lent = client.exclusive {
                delay(sampling)
                registry.total(Meters.CONNECTIONS)
            }
            lent shouldBe Outcome.Success(SHARED_LENT_DEDICATED)
            delay(sampling)
            registry.total(Meters.CONNECTIONS) shouldBe SHARED_POOLED_DEDICATED
        }

        test("counts next to another client on the same registry and is forgotten when it closes") {
            val registry = meterRegistry()
            val clients = listOf("orders", "sessions").map { label ->
                clientOf(ScriptedTransport(ScriptedServer()), isTimed = false) {
                    name = label
                    telemetry {
                        meters = registry
                        timeSource = testScheduler.timeSource
                    }
                }
            }
            clients.forEach { client -> client.connect() }
            delay(sampling)
            registry.total(Meters.CONNECTIONS) shouldBe clients.size.toDouble()
            clients.first().close()
            registry.total(Meters.CONNECTIONS) shouldBe 1.0
            clients.last().close()
            registry.total(Meters.CONNECTIONS) shouldBe 0.0
        }

        test("forgets the connections of a client whose scope is cancelled") {
            val registry = meterRegistry()
            val parent = CoroutineScope(backgroundScope.coroutineContext + Job())
            val client = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false, parent = parent) {
                telemetry { meters = registry }
            }
            client.connect()
            delay(sampling)
            registry.total(Meters.CONNECTIONS) shouldBe 1.0
            parent.cancel()
            delay(sampling)
            registry.total(Meters.CONNECTIONS) shouldBe 0.0
        }

        test("counts the replies whose caller left and the pushes nobody read") {
            val registry = meterRegistry()
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "GET" } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport, isTimed = false) {
                resilience { attempts = 1 }
                connection { pushCapacity = 1 }
                telemetry {
                    meters = registry
                    timeSource = testScheduler.timeSource
                }
            }
            val gone = async { client.execute(get("a")) }
            yield()
            gone.cancel()
            val channel = transport.channels.single()
            channel.send(bulk("late"))
            client.dedicated()
            transport.channels.last().sendRaw(pushes(listOf("a", "b")))
            testScheduler.runCurrent()
            registry.total(Meters.ORPHANED) shouldBe 1.0
            registry.total(Meters.DROPPED) shouldBe 1.0
            channel.isClosed shouldBe false
        }
    }

    context("a reply whose caller left").config(coroutineTestScope = true) {
        test("never reaches the next caller") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "GET" } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) { resilience { attempts = 1 } }
            val gone = async { client.execute(get("a")) }
            yield()
            gone.cancel()
            val next = async { client.execute(get("b")) }
            yield()
            transport.channels.single().send(bulk("first"))
            transport.channels.single().send(bulk("second"))
            next.await() shouldBe Outcome.Success("second")
        }
    }

    context("client tracking").config(coroutineTestScope = true) {
        test("passes on what it can read of an invalidation and ignores every other push") {
            val transport = ScriptedTransport(ScriptedServer())
            val client = clientOf(transport) { tracking { isEnabled = true } }
            client.connect()
            val seen = mutableListOf<Invalidation>()
            backgroundScope.launch { client.invalidations.toList(seen) }
            testScheduler.runCurrent()
            val channel = transport.channels.single()
            channel.send(push(bulk("message"), bulk("news"), bulk("x")))
            channel.send(push(integer(1)))
            channel.send(push())
            channel.send(push(bulk(INVALIDATE)))
            channel.send(push(bulk(INVALIDATE), elements(bulk("k"), integer(1))))
            channel.send(push(bulk(INVALIDATE), integer(1)))
            testScheduler.runCurrent()
            seen shouldBe listOf(
                Invalidation.Everything,
                Invalidation.Changed(listOf(Key.of("k"))),
                Invalidation.Everything,
            )
        }

        test("invalidates everything after it lost pushes") {
            val transport = ScriptedTransport(ScriptedServer())
            val client = clientOf(transport) {
                tracking { isEnabled = true }
                connection { pushCapacity = 1 }
            }
            client.connect()
            val seen = mutableListOf<Invalidation>()
            backgroundScope.launch { client.invalidations.toList(seen) }
            testScheduler.runCurrent()
            transport.channels.single().sendRaw(pushes(listOf("a", "b", "c", "d")))
            testScheduler.runCurrent()
            seen shouldContain Invalidation.Everything
            seen.last() shouldBe Invalidation.Changed(listOf(Key.of("d")))
        }
    }
})
