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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.execution.Batch
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.internal.Route
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Shard
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private val OTHER_FAILURE: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.TooLarge)
private val FIRST_SLOTS: List<IntRange> = listOf(0..9)
private val OTHER_SLOTS: List<IntRange> = listOf(0..8)
private val PRIMARY: Node = Node(id = "a", address = A, announced = A, isPrimary = true, isHealthy = true)
private val REPLICA: Node = Node(id = "b", address = B, announced = A, isPrimary = false, isHealthy = false)

class ValuesTest : FunSpec({
    context("a node") {
        test("is equal to a node with the same values only") {
            val same = Node(id = "a", address = A, announced = A, isPrimary = true, isHealthy = true)

            PRIMARY shouldBe same
            PRIMARY.hashCode() shouldBe same.hashCode()
            listOf(
                Node(id = "x", address = A, announced = A, isPrimary = true, isHealthy = true),
                Node(id = "a", address = B, announced = A, isPrimary = true, isHealthy = true),
                Node(id = "a", address = A, announced = B, isPrimary = true, isHealthy = true),
                Node(id = "a", address = A, announced = A, isPrimary = false, isHealthy = true),
                Node(id = "a", address = A, announced = A, isPrimary = true, isHealthy = false),
            ).forEach { other -> PRIMARY shouldNotBe other }
            PRIMARY shouldNotBe "a"
        }

        test("shows its id, address, role and health") {
            PRIMARY.toString() shouldBe "Node(a, $A, primary, healthy)"
            REPLICA.toString() shouldBe "Node(b, $B, replica, unhealthy)"
        }
    }

    context("a shard and a topology") {
        test("are equal to those with the same values only") {
            val shard = Shard(FIRST_SLOTS, PRIMARY, listOf(REPLICA))

            shard shouldBe Shard(FIRST_SLOTS, PRIMARY, listOf(REPLICA))
            shard.hashCode() shouldBe Shard(FIRST_SLOTS, PRIMARY, listOf(REPLICA)).hashCode()
            shard shouldNotBe Shard(OTHER_SLOTS, PRIMARY, listOf(REPLICA))
            shard shouldNotBe Shard(FIRST_SLOTS, REPLICA, listOf(REPLICA))
            shard shouldNotBe Shard(FIRST_SLOTS, PRIMARY, emptyList())
            shard shouldNotBe "shard"
            Topology(listOf(shard)) shouldBe Topology(listOf(shard))
            Topology(listOf(shard)).hashCode() shouldBe Topology(listOf(shard)).hashCode()
            Topology(listOf(shard)) shouldNotBe Topology.EMPTY
            Topology.EMPTY shouldNotBe "topology"
        }

        test("show their sizes") {
            val shard = Shard(listOf(0..9, 20..29), PRIMARY, listOf(REPLICA))

            shard.toString() shouldBe "Shard(20 slots, primary=$PRIMARY, 1 replicas)"
            Topology(listOf(shard)).toString() shouldBe "Topology(1 shards, 2 nodes)"
        }
    }

    context("a batch") {
        test("hands out results that are not executed until they settle") {
            val batch = Batch()
            val queued = batch.queue(get("k"))

            queued.result shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NotExecuted))
            queued.toString() shouldBe "Batched(GET)"
            batch.toString() shouldBe "Batch(1 commands)"
        }
    }

    context("an event") {
        test("is equal to an event with the same values only") {
            val failure = ClientFailure.Closed
            val events = listOf(
                ClusterEvent.Refreshed(cluster = "c", shards = 1, nodes = 2),
                ClusterEvent.RefreshFailed("c", failure),
                ClusterEvent.Moved(cluster = "c", slot = 1, node = A),
                ClusterEvent.RedirectRefused("c", 1),
                ClusterEvent.RedirectsExhausted("c", 1),
                ClusterEvent.Closed("c"),
            )
            val same = listOf(
                ClusterEvent.Refreshed(cluster = "c", shards = 1, nodes = 2),
                ClusterEvent.RefreshFailed("c", failure),
                ClusterEvent.Moved(cluster = "c", slot = 1, node = A),
                ClusterEvent.RedirectRefused("c", 1),
                ClusterEvent.RedirectsExhausted("c", 1),
                ClusterEvent.Closed("c"),
            )
            val others = listOf(
                listOf(
                    ClusterEvent.Refreshed(cluster = "d", shards = 1, nodes = 2),
                    ClusterEvent.Refreshed(cluster = "c", shards = 2, nodes = 2),
                    ClusterEvent.Refreshed(cluster = "c", shards = 1, nodes = 1),
                ),
                listOf(ClusterEvent.RefreshFailed("d", failure), ClusterEvent.RefreshFailed("c", OTHER_FAILURE)),
                listOf(
                    ClusterEvent.Moved(cluster = "d", slot = 1, node = A),
                    ClusterEvent.Moved(cluster = "c", slot = 2, node = A),
                    ClusterEvent.Moved(cluster = "c", slot = 1, node = B),
                ),
                listOf(ClusterEvent.RedirectRefused("d", 1), ClusterEvent.RedirectRefused("c", 2)),
                listOf(ClusterEvent.RedirectsExhausted("d", 1), ClusterEvent.RedirectsExhausted("c", 2)),
                listOf(ClusterEvent.Closed("d")),
            )

            events shouldBe same
            events.map(ClusterEvent::hashCode) shouldBe same.map(ClusterEvent::hashCode)
            events.zip(others).forEach { (event, variants) -> variants.forEach { other -> event shouldNotBe other } }
            events.forEach { event -> event shouldNotBe "event" }
            events.map(ClusterEvent::cluster) shouldBe List(events.size) { "c" }
        }

        test("shows the cluster, slots and nodes but no keys") {
            listOf(
                ClusterEvent.Refreshed(cluster = "c", shards = 1, nodes = 2),
                ClusterEvent.RefreshFailed("c", ClientFailure.Closed),
                ClusterEvent.Moved(cluster = "c", slot = 1, node = A),
                ClusterEvent.RedirectRefused("c", 1),
                ClusterEvent.RedirectsExhausted("c", 1),
                ClusterEvent.Closed("c"),
            ).map(ClusterEvent::toString) shouldBe listOf(
                "Refreshed(cluster=c, shards=1, nodes=2)",
                "RefreshFailed(cluster=c, failure=Closed)",
                "Moved(cluster=c, slot=1, node=$A)",
                "RedirectRefused(cluster=c, slot=1)",
                "RedirectsExhausted(cluster=c, slot=1)",
                "Closed(cluster=c)",
            )
        }
    }

    context("a route") {
        test("shows its primary and how many replicas it has") {
            Route(A, listOf(B)).toString() shouldBe "Route($A, 1 replicas)"
        }
    }
})
