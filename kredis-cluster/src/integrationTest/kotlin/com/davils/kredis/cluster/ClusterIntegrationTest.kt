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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.cluster

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.cluster.fixture.aliasOf
import com.davils.kredis.cluster.fixture.broken
import com.davils.kredis.cluster.fixture.del
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.keys
import com.davils.kredis.cluster.fixture.ping
import com.davils.kredis.cluster.fixture.popped
import com.davils.kredis.cluster.fixture.scanned
import com.davils.kredis.cluster.fixture.serverOf
import com.davils.kredis.cluster.fixture.set
import com.davils.kredis.cluster.fixture.shardOf
import com.davils.kredis.cluster.fixture.walked
import com.davils.kredis.cluster.fixture.withCluster
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Readiness
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val KEYS: Int = 30
private const val SHARDS: Int = 3
private const val NODES: Int = 6
private const val VALUE: String = "value"
private const val CLUSTER: String = "CLUSTER"
private const val SETSLOT: String = "SETSLOT"

private val CROSS_SLOT: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.CrossSlot)

class ClusterIntegrationTest : FunSpec({
    context("a cluster of three primaries and three replicas").config(enabledIf = { Docker.isAvailable }) {
        test("discovers its topology through the address map") {
            val servers = Servers.cluster()
            withCluster(servers) { cluster ->
                val topology = cluster.refresh().getOrNull() ?: Topology.EMPTY

                topology.shards.size shouldBe SHARDS
                topology.nodes.size shouldBe NODES
                cluster.check() shouldBe Health.Up
                cluster.execute(ping) shouldBe Outcome.Success("PONG")
            }
        }

        test("routes every key to the node that serves its slot") {
            withCluster(Servers.cluster()) { cluster ->
                val names = List(KEYS) { index -> "routed-$index" }
                names.forEach { name -> cluster.execute(set(key = name, value = name)) shouldBe Outcome.Success(Unit) }

                names.map { name -> cluster.execute(get(name)) } shouldBe names.map { name -> Outcome.Success(name) }
                names.map { name -> cluster.shardOf(name).aliasOf() }.toSet().size shouldBe SHARDS
                cluster.execute(keys("routed-0", "routed-1")) shouldBe Outcome.Failure(CROSS_SLOT)
                cluster.execute(keys("{routed}.a", "{routed}.b")) shouldBe Outcome.Success(listOf(null, null))
            }
        }

        test("refuses a walk of the keys across primaries and walks every primary with its own cursor") {
            withCluster(Servers.cluster()) { cluster ->
                val names = List(KEYS) { index -> "walked-$index" }
                names.forEach { name -> cluster.execute(set(key = name, value = name)) shouldBe Outcome.Success(Unit) }

                cluster.execute(scanned(cursor = "0", prefix = "walked-")) shouldBe Outcome.Failure(CROSS_SLOT)
                val walked = cluster.eachPrimary { scope -> walked(scope, prefix = "walked-") }
                val walks = walked.getOrNull().orEmpty()

                walks.size shouldBe SHARDS
                walks.flatten().sorted() shouldBe names.sorted()
            }
        }

        test("sends a pipeline to every node at once and settles the results in order") {
            withCluster(Servers.cluster()) { cluster ->
                val names = List(KEYS) { index -> "piped-$index" }
                cluster.pipeline { names.forEach { name -> queue(set(key = name, value = "$VALUE-$name")) } }

                val read = cluster.pipeline { names.map { name -> queue(get(name)) } }

                val queued = read.getOrNull().orEmpty()
                val results = queued.map(Queued<String?>::result)
                results shouldBe names.map { name -> Outcome.Success("$VALUE-$name") }
            }
        }

        test("runs transactions and exclusive scopes on the node of the slot of their key") {
            withCluster(Servers.cluster()) { cluster ->
                val first = "{account}.balance"
                val second = "{account}.history"
                val name = second
                val written = mutableListOf<Queued<Unit>>()

                val committed = cluster.transaction(Key.of(first)) {
                    watch(listOf(Key.of(first), Key.of(second)))
                    execute(set(key = "elsewhere", value = VALUE)) shouldBe Outcome.Failure(CROSS_SLOT)
                    commit {
                        written += queue(set(key = first, value = VALUE))
                        queue(set(key = second, value = VALUE))
                        name
                    }
                }
                val popped = cluster.exclusive(Key.of(first)) { block(popped("{account}.queue", 1.seconds)) }

                committed shouldBe Outcome.Success(TransactionResult.Committed(second))
                written.single().result shouldBe Outcome.Success(Unit)
                cluster.execute(get(second)) shouldBe Outcome.Success(VALUE)
                popped shouldBe Outcome.Success(Outcome.Success(null))
                cluster.block(popped("{account}.queue", 1.seconds)) shouldBe Outcome.Success(null)
            }
        }

        test("hands back transactions that a watched key aborted or a refused command failed") {
            withCluster(Servers.cluster()) { cluster ->
                val watched = "{ledger}.total"
                cluster.execute(set(key = watched, value = VALUE))

                val aborted = cluster.transaction(Key.of(watched)) {
                    watch(listOf(Key.of(watched)))
                    execute(get(watched)) shouldBe Outcome.Success(VALUE)
                    cluster.execute(set(key = watched, value = "$VALUE-changed"))
                    commit { queue(set(key = watched, value = VALUE)) }
                }
                val failed = cluster.transaction(Key.of(watched)) { commit { queue(broken(watched)) } }

                aborted shouldBe Outcome.Success(TransactionResult.Aborted)
                val failure = (failed.getOrNull() as? TransactionResult.Failed)?.failure as? ClientFailure.Server
                failure?.code shouldBe ErrorCode.ExecAbort
                cluster.execute(get(watched)) shouldBe Outcome.Success("$VALUE-changed")
            }
        }

        test("gives up a replica that does not answer in time and reads from it again once it answers") {
            val servers = Servers.cluster()
            val configure: ClusterBuilder.() -> Unit = {
                readFrom = ReadFrom.Replica
                node {
                    tls { isDisabled = true }
                    connection {
                        commandTimeout = 500.milliseconds
                        connectTimeout = 500.milliseconds
                    }
                }
            }
            withCluster(servers, configure) { cluster ->
                cluster.refresh()
                val name = "paused"
                cluster.execute(set(key = name, value = VALUE))
                Readiness.awaitUntil { cluster.execute(get(name)) == Outcome.Success(VALUE) }
                val replicas = cluster.shardOf(name).replicas
                val replica = servers.serverOf(replicas.first().aliasOf())

                replica.pause()
                val late = try {
                    listOf(cluster.execute(get(name)), cluster.execute(get(name)))
                } finally {
                    replica.resume()
                }

                late.forEach { result -> result.getOrNull() shouldBe null }
                Readiness.awaitUntil { cluster.execute(get(name)) == Outcome.Success(VALUE) }
                servers.awaitHealthy()
            }
        }

        test("reads from the replicas of a slot") {
            val registry = meterRegistry()
            val configure: ClusterBuilder.() -> Unit = {
                readFrom = ReadFrom.Replica
                meters = registry
            }
            withCluster(Servers.cluster(), configure) { cluster ->
                val name = "replicated"
                cluster.execute(set(key = name, value = VALUE)) shouldBe Outcome.Success(Unit)

                Readiness.awaitUntil { cluster.execute(get(name)) == Outcome.Success(VALUE) }

                registry.replicaReads() shouldBeGreaterThan 0.0
                cluster.drain(5.seconds) shouldBe true
            }
        }

        test("follows ASK while a slot migrates and MOVED once it moved") {
            val servers = Servers.cluster()
            withCluster(servers) { cluster ->
                cluster.refresh()
                val name = "migrating"
                val slotText = Slots.of(Key.of(name)).toString()
                val source = cluster.shardOf(name)
                val target = cluster.topology.value.shards
                    .first { shard -> shard != source }
                val sourceServer = servers.serverOf(source.aliasOf())
                val targetServer = servers.serverOf(target.aliasOf())
                cluster.execute(del(name))
                targetServer.cli(CLUSTER, SETSLOT, slotText, "IMPORTING", source.primary.id)
                sourceServer.cli(CLUSTER, SETSLOT, slotText, "MIGRATING", target.primary.id)

                cluster.execute(set(key = name, value = VALUE)) shouldBe Outcome.Success(Unit)
                cluster.execute(get(name)) shouldBe Outcome.Success(VALUE)
                servers.primaries.forEach { server ->
                    server.cli(
                        CLUSTER,
                        SETSLOT,
                        slotText,
                        "NODE",
                        target.primary.id,
                    )
                }
                cluster.execute(get(name)) shouldBe Outcome.Success(VALUE)

                Readiness.awaitUntil { cluster.shardOf(name).aliasOf() == target.aliasOf() }
                servers.awaitHealthy()
            }
        }

        test("follows the new primary after CLUSTER FAILOVER") {
            val servers = Servers.cluster()
            withCluster(servers) { cluster ->
                cluster.refresh()
                val name = "failing-over"
                val shard = cluster.shardOf(name)
                val promoted = shard.replicas.first()
                val replica = servers.serverOf(promoted.aliasOf())
                cluster.execute(set(key = name, value = VALUE)) shouldBe Outcome.Success(Unit)

                replica.cli(CLUSTER, "FAILOVER")
                Readiness.awaitUntil { replica.cli("ROLE").startsWith("master") }
                servers.awaitHealthy()

                cluster.execute(set(key = name, value = "$VALUE-after")) shouldBe Outcome.Success(Unit)
                cluster.execute(get(name)) shouldBe Outcome.Success("$VALUE-after")
                Readiness.awaitUntil {
                    cluster.refresh()
                    cluster.shardOf(name).primary.id == promoted.id
                }
            }
        }

        test("hands out the client of the node of a slot") {
            withCluster(Servers.cluster()) { cluster ->
                val name = "handed"
                cluster.execute(set(key = name, value = VALUE))

                val client = cluster.clientFor(Key.of(name)).getOrNull()

                client?.execute(get(name)) shouldBe Outcome.Success(VALUE)
                client shouldNotBe null
                cluster.toString() shouldContain "3 primaries"
            }
        }
    }
})

private fun MeterRegistry.replicaReads(): Double {
    val snapshot = snapshot()
    val points = snapshot.family(MetricName.of("kredis.cluster.replica.reads"))?.points.orEmpty()
    val replica = points.filter { point -> "replica" in point.labels.values }
    return replica.sumOf { point -> (point as? SumPoint)?.value ?: 0.0 }
}
