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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.FakePeer
import com.davils.kredis.cluster.fixture.FakeShard
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HIGH_SLOT
import com.davils.kredis.cluster.fixture.LOWER
import com.davils.kredis.cluster.fixture.LOW_KEY
import com.davils.kredis.cluster.fixture.UNSERVED
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.keys
import com.davils.kredis.cluster.fixture.ping
import com.davils.kredis.cluster.fixture.served
import com.davils.kredis.cluster.fixture.set
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private val CROSS_SLOT: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.CrossSlot)
private val HIGH: Key = Key.of(HIGH_KEY)
private val LOW: Key = Key.of(LOW_KEY)
private val TAGGED: Key = Key.of("{$HIGH_KEY}.copy")

class ClusterScopesTest : FunSpec({
    context("a transaction").config(coroutineTestScope = true) {
        test("runs on the primary of the slot of its key and commits the commands of that slot") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)
            val written = mutableListOf<Queued<String>>()

            val result = cluster.transaction(HIGH) {
                watch(listOf(HIGH, TAGGED)) shouldBe Outcome.Success(Unit)
                execute(get(HIGH_KEY)) shouldBe served(B)
                execute(ping) shouldBe served(B)
                commit { written += queue(set("{$HIGH_KEY}.copy")) }
            }

            result shouldBe Outcome.Success(TransactionResult.Committed(Unit))
            written.single().result shouldBe served(B)
            connector.last(B).commands shouldBe listOf("WATCH", "GET", "PING", "MULTI", "SET")
        }

        test("refuses commands and keys of other slots before anything is sent") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)
            val refused = mutableListOf<Queued<String>>()

            val result = cluster.transaction(HIGH) {
                execute(get(LOW_KEY)) shouldBe Outcome.Failure(CROSS_SLOT)
                watch(listOf(LOW)) shouldBe Outcome.Failure(CROSS_SLOT)
                commit {
                    queue(set(HIGH_KEY))
                    refused += queue(set(LOW_KEY))
                }
            }

            result shouldBe Outcome.Success(TransactionResult.Failed(CROSS_SLOT))
            refused.single().result shouldBe Outcome.Failure(CROSS_SLOT)
            connector.last(B).commands shouldBe emptyList()
        }

        test("hands back an aborted or failed commit") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)
            cluster.execute(get(HIGH_KEY))
            val peer = connector.last(B)

            peer.commitResult = TransactionResult.Aborted
            cluster.transaction(
                HIGH,
            ) { commit { queue(set(HIGH_KEY)) } } shouldBe Outcome.Success(TransactionResult.Aborted)
            peer.commitResult = TransactionResult.Failed(FakePeer.DOWN)
            cluster.transaction(HIGH) { commit { queue(set(HIGH_KEY)) } } shouldBe
                Outcome.Success(TransactionResult.Failed(FakePeer.DOWN))
            cluster.transaction(HIGH) { toString() } shouldBe Outcome.Success("SlotTransaction(slot=$HIGH_SLOT)")
        }

        test("fails when no node serves the slot of its key or the node is down") {
            val fake = FakeCluster(listOf(FakeShard(LOWER, A)))
            val cluster = clusterOf(connectorOf(fake))

            val unserved = cluster.transaction(HIGH) { }
            fake.stop(A)

            unserved shouldBe UNSERVED
            cluster.transaction(LOW) { } shouldBe Outcome.Failure(FakePeer.DOWN)
        }

        test("refreshes the topology after a redirect inside it") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            delay(ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL)
            val before = fake.shardRequests
            fake.move(HIGH_SLOT, A)

            val result = cluster.transaction(HIGH) { execute(get(HIGH_KEY)) }

            (result as Outcome.Success).value.failureOrNull() shouldBe
                ClientFailure.Server(ErrorCode.Moved, detail = "MOVED $HIGH_SLOT $A")
            fake.shardRequests shouldBe before + 1
            cluster.execute(get(HIGH_KEY)) shouldBe served(A)
        }
    }

    context("an exclusive scope").config(coroutineTestScope = true) {
        test("runs on the primary of the slot of its key") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)

            val result = cluster.exclusive(LOW) {
                val read = execute(get(LOW_KEY))
                val blocked = block(BlockingCommand(get(LOW_KEY), 1.seconds))
                listOf(read, blocked, execute(get(HIGH_KEY)), block(BlockingCommand(get(HIGH_KEY), null)))
            }

            result shouldBe Outcome.Success(
                listOf(served(A), served(A), Outcome.Failure(CROSS_SLOT), Outcome.Failure(CROSS_SLOT)),
            )
            cluster.exclusive(LOW) { toString() } shouldBe Outcome.Success("SlotExclusive(slot=${Slots.of(LOW)})")
        }

        test("fails when the node is down") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            fake.stop(A)

            cluster.exclusive(LOW) { } shouldBe Outcome.Failure(FakePeer.DOWN)
        }
    }
    context("a blocking command").config(coroutineTestScope = true) {
        test("runs on the primary of the slot of its keys, and on any primary without keys") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))

            cluster.block(BlockingCommand(get(LOW_KEY), 1.seconds)) shouldBe served(A)
            cluster.block(BlockingCommand(get(HIGH_KEY), null)) shouldBe served(B)
            cluster.block(BlockingCommand(ping, null)).failureOrNull() shouldBe null
        }

        test("is refused across slots and fails without a node that serves its slot") {
            val fake = FakeCluster(listOf(FakeShard(LOWER, A)))
            val cluster = clusterOf(connectorOf(fake))

            cluster.block(BlockingCommand(keys(LOW_KEY, HIGH_KEY), null)) shouldBe Outcome.Failure(CROSS_SLOT)
            cluster.block(BlockingCommand(get(HIGH_KEY), null)) shouldBe UNSERVED
            fake.stop(A)
            cluster.block(BlockingCommand(get(LOW_KEY), null)) shouldBe Outcome.Failure(FakePeer.DOWN)
        }
    }
})
