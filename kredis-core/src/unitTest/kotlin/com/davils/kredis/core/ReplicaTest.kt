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

import com.davils.kollect.core.health.HealthStatus
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.elements
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.incr
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.telemetry.ClientEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val PORT: Long = 6379L
private const val ROLE: String = "ROLE"
private const val REPLICA: String = "replica-1"
private const val REPLICA_NODE: String = "replica-1:6379"
private const val CONNECTED: String = "connected"
private const val CONNECTING: String = "connect"
private const val PROBES: Int = 3
private val PROBE: Duration = 11.seconds

private fun roleOf(state: String): Reply =
    elements(bulk("slave"), bulk("primary"), integer(PORT), bulk(state), integer(1))

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
class ReplicaTest : FunSpec({
    context("replicas").config(coroutineTestScope = true) {
        test("stop serving while their link to the primary is down and serve again once it is up") {
            val state = AtomicReference(CONNECTING)
            val server = ScriptedServer { command ->
                val name = command.first()
                listOf(roleOf(state.load())).takeIf { name == "ROLE" } ?: listOf(Reply.Nil).takeIf { name == "GET" }
            }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                replicas {
                    replica(REPLICA)
                    replica("replica-2")
                    readFrom = ReadFrom.PreferReplica
                }
            }
            client.execute(get("a")) shouldBe Outcome.Success(null)
            testScheduler.advanceTimeBy(11.seconds)
            client.check().status shouldBe HealthStatus.Degraded
            state.store(CONNECTED)
            testScheduler.advanceTimeBy(11.seconds)
            client.check().status shouldBe HealthStatus.Up
            client.execute(get("a")) shouldBe Outcome.Success(null)
            client.execute(get("a")) shouldBe Outcome.Success(null)
        }

        test("refuse reads that only a replica may serve while none serves") {
            val server = ScriptedServer { command -> listOf(roleOf(CONNECTING)).takeIf { command.first() == ROLE } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                replicas {
                    replica(REPLICA)
                    readFrom = ReadFrom.Replica
                }
            }
            testScheduler.advanceTimeBy(PROBE)
            client.execute(get("a")) shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NoReplica))
            transport.requests.map { request -> request.address.toString() } shouldBe listOf(REPLICA_NODE)
        }

        test("stop serving when they cannot be reached, cannot answer ROLE or were promoted") {
            val promoted = elements(bulk("master"), integer(0), elements())
            val garbled = elements(Reply.Status("slave"), bulk("primary"), integer(PORT), Reply.Status(CONNECTED))
            val server = ScriptedServer(refused = { command -> command.first() == ROLE }) { command ->
                listOf(promoted).takeIf { command.first() == ROLE }
            }
            val unreachable = clientOf(ScriptedTransport(server, unreachable = setOf(REPLICA_NODE))) {
                replicas { replica(REPLICA) }
            }
            unreachable.connect()
            testScheduler.advanceTimeBy(PROBE)
            unreachable.check().status shouldBe HealthStatus.Degraded
            val mute = clientOf(ScriptedTransport(server)) { replicas { replica(REPLICA) } }
            mute.connect()
            testScheduler.advanceTimeBy(PROBE)
            mute.check().status shouldBe HealthStatus.Degraded
            listOf(promoted, garbled, integer(1)).forEach { answer ->
                val answering = ScriptedServer { command -> listOf(answer).takeIf { command.first() == ROLE } }
                val client = clientOf(ScriptedTransport(answering)) { replicas { replica(REPLICA) } }
                testScheduler.advanceTimeBy(PROBE)
                client.check().status shouldBe HealthStatus.Degraded
            }
        }

        test("report a change of their state only once") {
            val server = ScriptedServer { command -> listOf(roleOf(CONNECTING)).takeIf { command.first() == ROLE } }
            val bus = testEventBus(backgroundScope)
            val topic = bus.declare(ClientEvent.TOPIC).getOrThrow()
            val seen = mutableListOf<ClientEvent>()
            backgroundScope.launch { topic.events().collect { envelope -> seen += envelope.payload } }
            testScheduler.runCurrent()
            clientOf(ScriptedTransport(server), isTimed = false) {
                replicas { replica(REPLICA) }
                telemetry {
                    events = bus
                    timeSource = testScheduler.timeSource
                }
            }
            testScheduler.advanceTimeBy(PROBE * PROBES)
            testScheduler.runCurrent()
            seen.filterIsInstance<ClientEvent.ReplicaChanged>() shouldBe listOf(
                ClientEvent.ReplicaChanged(client = "redis", node = REPLICA_NODE, isServing = false),
            )
        }

        test("neither bring down nor bring up the health that the primary decides") {
            val server = ScriptedServer { command -> listOf(roleOf(CONNECTED)).takeIf { command.first() == ROLE } }
            val primaryDown = ScriptedTransport(server, unreachable = setOf("localhost:6379"))
            val reading = clientOf(primaryDown) {
                resilience { attempts = 1 }
                replicas {
                    replica(REPLICA)
                    readFrom = ReadFrom.PreferReplica
                }
            }
            reading.connect()
            reading.check().status shouldBe HealthStatus.Down
            reading.execute(get("a"))
            reading.check().status shouldBe HealthStatus.Down
            val replicaDown = ScriptedTransport(server, unreachable = setOf(REPLICA_NODE))
            val waiting = clientOf(replicaDown) {
                resilience { attempts = 1 }
                replicas { replica(REPLICA) }
            }
            testScheduler.advanceTimeBy(PROBE)
            waiting.check().status shouldBe HealthStatus.Degraded
        }

        test("serve no writes") {
            val transport = ScriptedTransport(ScriptedServer())
            val client = clientOf(transport) {
                replicas {
                    replica(REPLICA)
                    readFrom = ReadFrom.Replica
                }
            }
            client.execute(incr("a"))
            val request = transport.requests.single()
            request.address.toString() shouldBe "localhost:6379"
        }
    }
})
