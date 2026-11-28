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

package com.davils.kredis.cluster.internal

import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.DrainingPeer
import com.davils.kredis.core.redis
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.Duration.Companion.seconds

private val RETIRE = 5.seconds
private val BEFORE = 4.seconds
private val PAST = 2.seconds

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.peersOf(created: MutableList<DrainingPeer>): Peers {
    val dispatcher = UnconfinedTestDispatcher(testScheduler)
    val connector = PeerConnector { address ->
        val peer = DrainingPeer(address, redis(backgroundScope, dispatcher) { tls { isDisabled = true } })
        created += peer
        peer
    }
    return Peers(connector = connector, scope = backgroundScope, retireTimeout = RETIRE)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PeersTest : FunSpec({
    context("the peers of a cluster").config(coroutineTestScope = true) {
        test("close a peer that a refresh or a redirect builds after the cluster closed") {
            val created = mutableListOf<DrainingPeer>()
            val peers = peersOf(created)
            peers.at(A)

            peers.close()
            val late = peers.at(B)

            created.map(DrainingPeer::closes) shouldBe listOf(1, 1)
            (late as DrainingPeer).closes shouldBe 1
            peers.all() shouldBe emptyList()
        }

        test("drain a peer that left the topology before they close it") {
            val created = mutableListOf<DrainingPeer>()
            val peers = peersOf(created)
            val stale = peers.at(A) as DrainingPeer
            val kept = peers.at(B) as DrainingPeer

            peers.retain(setOf(B))
            testScheduler.advanceTimeBy(BEFORE)

            stale.closes shouldBe 0
            peers.all() shouldBe listOf(kept)
            stale.idle.complete(Unit)
            testScheduler.runCurrent()
            stale.closes shouldBe 1
            kept.closes shouldBe 0
        }

        test("close a peer that left the topology once its drain ran out of time") {
            val created = mutableListOf<DrainingPeer>()
            val peers = peersOf(created)
            val stale = peers.at(A) as DrainingPeer

            peers.retain(emptySet())
            testScheduler.advanceTimeBy(BEFORE)
            stale.closes shouldBe 0
            testScheduler.advanceTimeBy(PAST)

            stale.closes shouldBe 1
        }

        test("close a peer that is still draining when they close") {
            val created = mutableListOf<DrainingPeer>()
            val peers = peersOf(created)
            val stale = peers.at(A) as DrainingPeer
            peers.retain(emptySet())

            peers.close()

            (stale.closes >= 1) shouldBe true
        }
    }
})
