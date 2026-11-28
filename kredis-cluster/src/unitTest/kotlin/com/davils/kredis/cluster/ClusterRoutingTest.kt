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

package com.davils.kredis.cluster

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.C
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.FakePeer
import com.davils.kredis.cluster.fixture.FakeShard
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HIGH_SLOT
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.cluster.fixture.LOWER
import com.davils.kredis.cluster.fixture.LOW_KEY
import com.davils.kredis.cluster.fixture.LOW_SLOT
import com.davils.kredis.cluster.fixture.UNSERVED
import com.davils.kredis.cluster.fixture.addressOf
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.failing
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.keys
import com.davils.kredis.cluster.fixture.ping
import com.davils.kredis.cluster.fixture.served
import com.davils.kredis.cluster.fixture.valueOf
import com.davils.kredis.cluster.internal.Meters
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.reply.Decoders
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private const val GET: String = "GET"

private fun scanOf(name: String): Command<String> = command(name, Decoders.text, Safety.ReadOnly) { token("0") }

private fun walk(cursor: String): Command<String> = command("SCAN", Decoders.text, Safety.ReadOnly) { token(cursor) }

private fun codeOf(result: Outcome<*, ClientFailure>): ErrorCode? =
    (result.failureOrNull() as? ClientFailure.Server)?.code

class ClusterRoutingTest : FunSpec({
    context("routing").config(coroutineTestScope = true) {
        test("sends a command to the primary that serves the slot of its key") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))

            cluster.execute(get(LOW_KEY)) shouldBe served(A)
            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
            cluster.toString() shouldBe "Cluster(cluster, 2 primaries, open)"
        }

        test("sends commands without keys to the primaries in turn") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))

            cluster.execute(ping) shouldBe served(A)
            cluster.execute(ping) shouldBe served(B)
        }

        test("refuses keys that hash to different slots and counts the refusal") {
            val registry = meterRegistry()
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES))) {
                seed(HOST, A.port)
                meters = registry
            }

            cluster.execute(keys(LOW_KEY, HIGH_KEY)) shouldBe
                Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.CrossSlot))
            cluster.execute(keys("{user}.a", "{user}.b")).failureOrNull() shouldBe null
            registry.valueOf(Meters.CROSS_SLOT) shouldBe 1.0
        }

        test("reports a slot that no node serves as a cluster that is down") {
            val cluster = clusterOf(connectorOf(FakeCluster(listOf(FakeShard(LOWER, A)))))

            cluster.execute(get(HIGH_KEY)) shouldBe UNSERVED
            cluster.check() shouldBe Health.degraded(ReasonCode.StateMatched)
        }

        test("asks the seeds for commands without keys while the topology is unknown") {
            val fake = FakeCluster(HALVES)
            fake.stop(A)
            val cluster = clusterOf(connectorOf(fake))

            cluster.execute(ping) shouldBe Outcome.Failure(FakePeer.DOWN)
            cluster.check().status shouldBe HealthStatus.Down
        }

        test("refuses a walk of the keys without keys, which would mix the cursors of the primaries") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)
            val crossSlot = Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.CrossSlot))

            cluster.execute(walk("0")) shouldBe crossSlot
            cluster.execute(walk("17")) shouldBe crossSlot
            cluster.execute(scanOf("scan")) shouldBe crossSlot
            val piped = cluster.pipeline { queue(walk("0")) }.getOrNull()
            piped?.result shouldBe crossSlot
            connector.calls(A, "SCAN") + connector.calls(B, "SCAN") shouldBe 0
        }

        test("walks every primary in turn, each with its own cursor") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)

            val walks = cluster.eachPrimary { scope -> scope.execute(walk("0")) }

            walks shouldBe Outcome.Success(listOf(served(A), served(B)))
            connector.calls(A, "SCAN") shouldBe 1
            connector.calls(B, "SCAN") shouldBe 1
        }

        test("ends a walk of the primaries at the first one that fails, or without primaries") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            cluster.refresh()
            fake.stop(A)

            cluster.eachPrimary { scope -> scope.execute(walk("0")) } shouldBe Outcome.Failure(FakePeer.DOWN)
            val empty = FakeCluster(HALVES)
            empty.stop(A)
            clusterOf(connectorOf(empty)).eachPrimary { scope -> scope.execute(ping) } shouldBe UNSERVED
        }

        test("passes errors of the server through") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))

            codeOf(cluster.execute(failing(LOW_KEY))) shouldBe ErrorCode.WrongType
        }
    }

    context("redirects").config(coroutineTestScope = true) {
        test("follow MOVED and remember the new owner") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector)
            fake.move(HIGH_SLOT, A)

            cluster.execute(get(HIGH_KEY)) shouldBe served(A)
            cluster.execute(get(HIGH_KEY)) shouldBe served(A)

            connector.calls(B, GET) shouldBe 1
        }

        test("follow ASK once without changing the owner") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector)
            fake.migrate(HIGH_SLOT, A)

            cluster.execute(get(HIGH_KEY)) shouldBe served(A)
            cluster.execute(get(HIGH_KEY)) shouldBe served(A)

            connector.calls(B, GET) shouldBe 2
            connector.at(A).sumOf(FakePeer::asked) shouldBe 2
        }

        test("stop after the configured number of hops with the last redirect") {
            val fake = FakeCluster(HALVES)
            fake.bounce(HIGH_SLOT)
            val registry = meterRegistry()
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                maxRedirects = 2
                meters = registry
            }

            codeOf(cluster.execute(get(HIGH_KEY))) shouldBe ErrorCode.Moved
            registry.valueOf(Meters.REDIRECTS, "exhausted") shouldBe 1.0
            registry.valueOf(Meters.REDIRECTS, "moved") shouldBe 2.0
        }

        test("never go to a node outside the known topology") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val recorder = EventRecorder<ClusterEvent>()
            val bus = testEventBus(backgroundScope) { topic(ClusterEvent.TOPIC) }
            bus[ClusterEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                events = bus
            }
            cluster.refresh()
            fake.redirect(HIGH_SLOT, C)

            codeOf(cluster.execute(get(HIGH_KEY))) shouldBe ErrorCode.Moved

            connector.at(C) shouldBe emptyList()
            delay(1.seconds)
            recorder.payloads shouldContain ClusterEvent.RedirectRefused(ClusterBuilder.DEFAULT_NAME, HIGH_SLOT)
        }

        test("go to a node that a refresh of the topology lists") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector)
            fake.move(HIGH_SLOT, C)
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)

            cluster.execute(get(HIGH_KEY)) shouldBe served(C)
            cluster.topology.value.nodes
                .map { node -> node.address } shouldContain C
        }

        test("go to a node that only a refresh of the topology reveals") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector)
            cluster.refresh()
            fake.move(LOW_SLOT, C)
            fake.migrate(HIGH_SLOT, C)
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)

            cluster.execute(get(HIGH_KEY)) shouldBe served(C)
            connector.last(C).asked shouldBe 1
        }

        test("go to a node that the address map rewrites") {
            val hidden = addressOf(port = 6379, host = "10.0.0.3")
            val fake = FakeCluster(HALVES, announce = { address -> hidden.takeIf { address == C } ?: address })
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                addressMap {
                    from("10.0.0.3", hidden.port).to(HOST, C.port)
                }
            }
            cluster.refresh()
            fake.redirect(HIGH_SLOT, C)

            cluster.execute(get(HIGH_KEY)) shouldBe served(C)
        }

        test("leave a node that the refreshed topology no longer lists") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                addressMap = AddressMap { address -> address }
            }
            fake.move(HIGH_SLOT, C)
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)
            cluster.execute(get(HIGH_KEY)) shouldBe served(C)
            fake.move(HIGH_SLOT, B)

            cluster.refresh()

            connector.last(C).isClosed shouldBe true
            connector.last(A).isClosed shouldBe false
        }

        test("read a redirect without a host as one to the host of the node that was asked") {
            val fake = FakeCluster(HALVES)
            fake.forge(HIGH_SLOT, "MOVED $HIGH_SLOT :${A.port.value}")
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                maxRedirects = 1
            }

            codeOf(cluster.execute(get(HIGH_KEY))) shouldBe ErrorCode.Moved
            cluster.toString() shouldContain "2 primaries"
        }

        test("pass a malformed redirect through as the error it is") {
            val fake = FakeCluster(HALVES)
            fake.forge(HIGH_SLOT, "MOVED nonsense")
            val cluster = clusterOf(connectorOf(fake))

            val failure = cluster.execute(get(HIGH_KEY)).failureOrNull()

            failure.shouldBeInstanceOf<ClientFailure.Server>()
            failure.code shouldBe ErrorCode.Moved
        }
    }
})
