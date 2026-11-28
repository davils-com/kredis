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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.FakeShard
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HIGH_SLOT
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.cluster.fixture.LOWER
import com.davils.kredis.cluster.fixture.LOW_SLOT
import com.davils.kredis.cluster.fixture.UNSERVED
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.ping
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.failure.ClientFailure
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlin.time.Duration.Companion.seconds

class ClusterLifecycleTest : FunSpec({
    context("the clients of the nodes").config(coroutineTestScope = true) {
        test("are handed out for a slot and for a key") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)

            val low = cluster.nodeFor(LOW_SLOT).getOrNull()
            val high = cluster.clientFor(Key.of(HIGH_KEY)).getOrNull()

            low shouldBe connector.last(A).client
            high shouldBe connector.last(B).client
            cluster.drain(1.seconds) shouldBe true
        }

        test("are drained only once no call of the cluster runs, even one that no node holds") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))
            val gate = CompletableDeferred<Unit>()
            val call = backgroundScope.async { cluster.exclusive(Key.of(HIGH_KEY)) { gate.await() } }
            testScheduler.runCurrent()

            cluster.drain(1.seconds) shouldBe false
            gate.complete(Unit)
            call.await()

            cluster.drain(1.seconds) shouldBe true
        }

        test("are not handed out for a slot that no node serves or that does not exist") {
            val cluster = clusterOf(connectorOf(FakeCluster(listOf(FakeShard(LOWER, A)))))

            cluster.nodeFor(HIGH_SLOT) shouldBe UNSERVED
            shouldThrow<IllegalArgumentException> { cluster.nodeFor(Slots.COUNT) }
            shouldThrow<IllegalArgumentException> { cluster.nodeFor(-1) }
        }
    }

    context("a closed cluster").config(coroutineTestScope = true) {
        test("refuses every call, closes its nodes and tells about it") {
            val recorder = EventRecorder<ClusterEvent>()
            val bus = testEventBus(backgroundScope) { topic(ClusterEvent.TOPIC) }
            bus[ClusterEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                events = bus
            }
            cluster.execute(get(HIGH_KEY))

            cluster.close()
            cluster.close()

            val closed = Outcome.Failure(ClientFailure.Closed)
            cluster.isClosed shouldBe true
            cluster.execute(ping) shouldBe closed
            cluster.refresh() shouldBe closed
            cluster.pipeline { queue(ping) } shouldBe closed
            cluster.block(BlockingCommand(ping, null)) shouldBe closed
            cluster.transaction(Key.of(HIGH_KEY)) { } shouldBe closed
            cluster.exclusive(Key.of(HIGH_KEY)) { } shouldBe closed
            cluster.nodeFor(HIGH_SLOT) shouldBe closed
            cluster.check() shouldBe Health.down(ReasonCode.Reported)
            cluster.toString() shouldBe "Cluster(cluster, 2 primaries, closed)"
            connector.peers.all { peer -> peer.isClosed } shouldBe true
            recorder.awaitCount(2).last().payload shouldBe ClusterEvent.Closed(ClusterBuilder.DEFAULT_NAME)
        }
    }
})
