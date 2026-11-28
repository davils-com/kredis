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
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.C
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.FakePeer
import com.davils.kredis.cluster.fixture.FakeShard
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.cluster.fixture.LOWER
import com.davils.kredis.cluster.fixture.LOW_KEY
import com.davils.kredis.cluster.fixture.REPLICA
import com.davils.kredis.cluster.fixture.UNSERVED
import com.davils.kredis.cluster.fixture.UPPER
import com.davils.kredis.cluster.fixture.addressOf
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.idOf
import com.davils.kredis.cluster.fixture.refreshed
import com.davils.kredis.cluster.fixture.served
import com.davils.kredis.cluster.fixture.valueOf
import com.davils.kredis.cluster.internal.Meters
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Shard
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.reply.Reply
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val NODES: Int = 3
private const val ORDERS: String = "orders"
private const val CALLS: Int = 50
private const val POISONED: Int = 10
private const val POISON_PORT: Int = 7_100

private val STALL = 1.hours
private val BLACKHOLE = 3.seconds

private fun nodeOf(address: ServerAddress, isPrimary: Boolean, announced: ServerAddress = address): Node = Node(
    id = idOf(address),
    address = address,
    announced = announced,
    isPrimary = isPrimary,
    isHealthy = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ClusterTopologyTest : FunSpec({
    context("the topology").config(coroutineTestScope = true) {
        test("is discovered from the first seed that answers") {
            val fake = FakeCluster(HALVES)
            fake.stop(C)
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, C.port)
                seed(HOST, A.port)
            }

            val expected = Topology(
                listOf(
                    Shard(listOf(LOWER), nodeOf(A, isPrimary = true), listOf(nodeOf(REPLICA, isPrimary = false))),
                    Shard(listOf(UPPER), nodeOf(B, isPrimary = true), emptyList()),
                ),
            )
            cluster.refresh() shouldBe Outcome.Success(expected)
            cluster.topology.value shouldBe expected
            cluster.topology.value.nodes.size shouldBe NODES
            cluster.check() shouldBe Health.Up
        }

        test("cannot be discovered when no seed answers") {
            val fake = FakeCluster(HALVES)
            fake.stop(A)
            val cluster = clusterOf(connectorOf(fake))

            cluster.refresh() shouldBe Outcome.Failure(FakePeer.DOWN)
            cluster.execute(get(LOW_KEY)) shouldBe UNSERVED
            cluster.topology.value shouldBe Topology.EMPTY
        }

        test("may be empty without the cluster being down") {
            val fake = FakeCluster(HALVES)
            fake.shardsReply = Reply.Elements(emptyList())
            val cluster = clusterOf(connectorOf(fake))

            cluster.refresh() shouldBe Outcome.Success(Topology.EMPTY)
            cluster.check() shouldBe Health.Up
        }

        test("is read from the flat replies of RESP2") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES, isFlat = true)))

            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
        }

        test("is refreshed right away and then on its interval") {
            val fake = FakeCluster(HALVES)
            clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                refreshInterval = 1.minutes
            }

            delay(1.seconds)
            fake.shardRequests shouldBe 1
            delay(1.minutes)

            fake.shardRequests shouldBe 2
        }

        test("announces the ports of TLS to nodes that speak TLS") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake, isTls = true))

            val nodes = cluster.refreshed().nodes
            val ports = nodes.map { node -> node.address.port.value }

            ports shouldBe listOf(A, REPLICA, B).map { address -> address.port.value + FakeCluster.TLS_OFFSET }
        }

        test("keeps the previous topology when an answer is malformed") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            val previous = cluster.topology.value
            fake.shardsReply = Reply.Status(ORDERS)

            val refused = cluster.refresh()

            refused.failureOrNull().shouldBeInstanceOf<ClientFailure.Decode>()

            cluster.topology.value shouldBe previous
            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
        }

        test("maps the announced addresses through the address map") {
            val hidden = addressOf(port = 6379, host = "10.0.0.2")
            val fake = FakeCluster(HALVES, announce = { address -> hidden.takeIf { address == B } ?: address })
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                addressMap = AddressMap { address -> B.takeIf { address == hidden } ?: address }
            }

            val nodes = cluster.refreshed().nodes

            nodes.last() shouldBe nodeOf(B, isPrimary = true, announced = hidden)
            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
        }

        test("keeps an address that the address map fails to map") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES))) {
                seed(HOST, A.port)
                addressMap = AddressMap { address -> error("cannot map $address") }
            }

            val nodes = cluster.refreshed().nodes

            nodes.first() shouldBe nodeOf(A, isPrimary = true)
        }

        test("is reported through meters and events") {
            val registry = meterRegistry()
            val recorder = EventRecorder<ClusterEvent>()
            val bus = testEventBus(backgroundScope) { topic(ClusterEvent.TOPIC) }
            bus[ClusterEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake)) {
                name = ORDERS
                seed(HOST, A.port)
                meters = registry
                events = bus
            }
            listOf(A, B, REPLICA).forEach(fake::stop)
            cluster.refresh()

            recorder.awaitCount(2).map { envelope -> envelope.payload } shouldBe listOf(
                ClusterEvent.Refreshed(cluster = ORDERS, shards = 2, nodes = NODES),
                ClusterEvent.RefreshFailed(ORDERS, FakePeer.DOWN),
            )
            registry.valueOf(Meters.REFRESHES, "refreshed") shouldBe 1.0
            registry.valueOf(Meters.REFRESHES, "failed") shouldBe 1.0
        }
    }

    context("refreshes of the topology").config(coroutineTestScope = true) {
        test("gather what uncovered slots ask for into one refresh per interval") {
            val fake = FakeCluster(listOf(FakeShard(LOWER, A)))
            val cluster = clusterOf(connectorOf(fake))
            val first = fake.shardRequests

            repeat(CALLS) { cluster.execute(get(HIGH_KEY)) shouldBe UNSERVED }
            fake.shardRequests shouldBe first
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)
            fake.shardRequests shouldBe first + 1
            repeat(CALLS) { cluster.execute(get(HIGH_KEY)) shouldBe UNSERVED }
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)

            fake.shardRequests shouldBe first + 2
        }

        test("gather what failed connections ask for into one refresh per interval") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            val first = fake.shardRequests
            fake.stop(B)

            repeat(CALLS) { cluster.execute(get(HIGH_KEY)) shouldBe Outcome.Failure(FakePeer.DOWN) }
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)

            fake.shardRequests shouldBe first + 1
        }

        test("may follow one another without a pause when the least interval is zero") {
            val fake = FakeCluster(listOf(FakeShard(LOWER, A)))
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                minRefreshInterval = Duration.ZERO
            }
            val first = fake.shardRequests

            repeat(CALLS) { cluster.execute(get(HIGH_KEY)) }

            fake.shardRequests shouldBe first + CALLS
        }

        test("end at their deadline and release the next refresh") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            cluster.refresh()
            listOf(A, B).forEach { node -> fake.stall(node, STALL) }
            val started = testScheduler.currentTime

            val refreshed = cluster.refresh()

            val limit = ClusterBuilder.DEFAULT_REFRESH_TIMEOUT
            refreshed shouldBe Outcome.Failure(ClientFailure.Timeout(limit = limit, phase = Phase.Reply))
            testScheduler.currentTime - started shouldBe ClusterBuilder.DEFAULT_REFRESH_TIMEOUT.inWholeMilliseconds
            listOf(A, B).forEach(fake::unstall)
            cluster.refresh().isSuccess shouldBe true
            cluster.topology.value.shards.size shouldBe 2
        }

        test("ask the seeds right after the first primary of a topology of unreachable nodes") {
            val poisoned = List(POISONED) { index ->
                val width = Slots.COUNT / POISONED
                val last = (width * (index + 1)).takeIf { index < POISONED - 1 } ?: Slots.COUNT
                FakeShard(width * index until last, addressOf(POISON_PORT + index))
            }
            val fake = FakeCluster(poisoned)
            val cluster = clusterOf(connectorOf(fake)) { seed(HOST, C.port) }
            cluster.refresh()
            poisoned.forEach { shard -> fake.stall(shard.primary, BLACKHOLE) }
            val started = testScheduler.currentTime

            val refreshed = cluster.refresh()

            refreshed.isSuccess shouldBe true
            testScheduler.currentTime - started shouldBe BLACKHOLE.inWholeMilliseconds
        }
    }
})
