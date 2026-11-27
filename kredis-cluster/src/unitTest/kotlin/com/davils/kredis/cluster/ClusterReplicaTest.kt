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

import com.davils.kollect.core.meterRegistry
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.FakePeer
import com.davils.kredis.cluster.fixture.FakeShard
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.cluster.fixture.LOWER
import com.davils.kredis.cluster.fixture.LOW_KEY
import com.davils.kredis.cluster.fixture.LOW_SLOT
import com.davils.kredis.cluster.fixture.REPLICA
import com.davils.kredis.cluster.fixture.UPPER
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.failing
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.served
import com.davils.kredis.cluster.fixture.serverCode
import com.davils.kredis.cluster.fixture.set
import com.davils.kredis.cluster.fixture.valueOf
import com.davils.kredis.cluster.internal.Meters
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Decoders
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ClusterReplicaTest : FunSpec({
    context("reads from replicas").config(coroutineTestScope = true) {
        test("run on a replica of the slot and fall back to the primary where it has none") {
            val registry = meterRegistry()
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                readFrom = ReadFrom.PreferReplica
                meters = registry
            }

            cluster.execute(get(LOW_KEY)) shouldBe served(REPLICA)
            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
            cluster.execute(set(LOW_KEY)) shouldBe served(A)

            connector.last(REPLICA).reads shouldBe 1
            registry.valueOf(Meters.REPLICA_READS, "replica") shouldBe 1.0
            registry.valueOf(Meters.REPLICA_READS, "primary") shouldBe 1.0
        }

        test("fail without a replica when only replicas may serve") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES))) {
                seed(HOST, A.port)
                readFrom = ReadFrom.Replica
            }

            cluster.execute(get(LOW_KEY)) shouldBe served(REPLICA)
            cluster.execute(
                get(HIGH_KEY),
            ) shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NoReplica))
        }

        test("fall back to the primary when the replica is down, unless only replicas may serve") {
            val fake = FakeCluster(HALVES)
            fake.stop(REPLICA)
            val preferring = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                readFrom = ReadFrom.PreferReplica
            }
            val insisting = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                readFrom = ReadFrom.Replica
            }

            preferring.execute(get(LOW_KEY)) shouldBe served(A)
            insisting.execute(get(LOW_KEY)) shouldBe Outcome.Failure(FakePeer.DOWN)
        }

        test("pass an error of the replica through") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES))) {
                seed(HOST, A.port)
                readFrom = ReadFrom.PreferReplica
            }

            cluster.execute(failing(LOW_KEY)).serverCode() shouldBe ErrorCode.WrongType
        }

        test("follow a redirect of a replica that no longer serves the slot") {
            val shards = listOf(FakeShard(LOWER, A, listOf(REPLICA)), FakeShard(UPPER, B))
            val fake = FakeCluster(shards)
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                readFrom = ReadFrom.Replica
            }
            cluster.refresh()
            fake.move(LOW_SLOT, B)

            cluster.execute(get(LOW_KEY)) shouldBe served(B)
        }

        test("keep commands that need a connection of their own on the primary") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                readFrom = ReadFrom.Replica
            }
            val read = command("XREAD", Decoders.text, Safety.ReadOnly) { key(Key.of(LOW_KEY)) }

            cluster.execute(read) shouldBe served(A)
            connector.at(REPLICA) shouldBe emptyList()
        }
    }
})
