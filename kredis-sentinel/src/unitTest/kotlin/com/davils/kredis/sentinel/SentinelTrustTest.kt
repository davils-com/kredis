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

package com.davils.kredis.sentinel

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.fixture.CheckedConnector
import com.davils.kredis.sentinel.fixture.FakeWorld
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.Q
import com.davils.kredis.sentinel.fixture.R
import com.davils.kredis.sentinel.fixture.S1
import com.davils.kredis.sentinel.fixture.S2
import com.davils.kredis.sentinel.fixture.S3
import com.davils.kredis.sentinel.fixture.addressOf
import com.davils.kredis.sentinel.fixture.connectorOf
import com.davils.kredis.sentinel.fixture.sentinelOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private const val FOREIGN: String = "10.9.9.9"
private const val ROGUE_PORT: Int = 40_000

private val ROGUE = addressOf(ROGUE_PORT)
private val OUTSIDE = addressOf(port = P.port.value, host = FOREIGN)

private fun readingConfiguration(): SentinelConfiguration {
    val builder = SentinelBuilder()
    builder.sentinel(HOST, S1.port)
    builder.readFrom = ReadFrom.PreferReplica
    return builder.build()
}

@OptIn(ExperimentalCoroutinesApi::class)
class SentinelTrustTest : FunSpec({
    context("the sentinels a sentinel names").config(coroutineTestScope = true) {
        test("are learned only from a sentinel whose primary was confirmed") {
            val world = FakeWorld(primary = P)
            world.announce(sentinel = S1, address = Q)
            world.demote(Q)
            world.listPeers(sentinel = S1, listed = listOf(ROGUE))
            world.listPeers(sentinel = S2, listed = listOf(S3))
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                sentinel(HOST, S2.port)
            }

            sentinel.refresh() shouldBe Outcome.Success(P)

            connector.sentinels.map { peer -> peer.address } shouldBe listOf(S1, S2, S3)
        }

        test("are forgotten once the latest confirmed answer no longer names them") {
            val world = FakeWorld(primary = P, peers = listOf(S2, S3))
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector)
            sentinel.refresh()
            sentinel.toString() shouldBe "Sentinel(sentinel, primary=$P, 3 sentinels, open)"

            world.peers = emptyList()
            sentinel.refresh()

            sentinel.toString() shouldBe "Sentinel(sentinel, primary=$P, 1 sentinels, open)"
            connector.sentinels.filter { peer -> peer.address != S1 }.all { peer -> peer.isClosed } shouldBe true
        }
    }

    context("the replicas a sentinel names").config(coroutineTestScope = true) {
        test("are read from only once their role confirms them") {
            val world = FakeWorld(primary = P, replicas = listOf(R, Q))
            world.masquerade(Q)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                readFrom = ReadFrom.PreferReplica
            }

            sentinel.refresh() shouldBe Outcome.Success(P)

            connector.data.single().replicas shouldBe listOf(R)
            connector.probes.all { probe -> probe.isClosed } shouldBe true
        }

        test("are left out when no client can be built to ask for their role") {
            val world = FakeWorld(primary = P, replicas = listOf(R))
            val fake = connectorOf(world)
            val connector = CheckedConnector(fake = fake, real = fake, isProbing = false)
            val sentinel = Sentinel(
                configuration = readingConfiguration(),
                connector = connector,
                parent = backgroundScope,
                dispatcher = UnconfinedTestDispatcher(testScheduler),
            )

            sentinel.refresh() shouldBe Outcome.Success(P)

            fake.data.last().replicas shouldBe emptyList()
        }

        test("keep the client of the primary when they come in another order") {
            val world = FakeWorld(primary = P, replicas = listOf(R, Q))
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                readFrom = ReadFrom.PreferReplica
            }
            sentinel.refresh()

            world.replicas = listOf(Q, R)
            sentinel.refresh()

            connector.data.size shouldBe 1
            connector.data.single().isClosed shouldBe false
        }
    }

    context("an address filter").config(coroutineTestScope = true) {
        test("refuses a primary outside it and asks the next sentinel") {
            val world = FakeWorld(primary = P, replicas = listOf(R, OUTSIDE), peers = listOf(OUTSIDE, S3))
            world.announce(sentinel = S1, address = OUTSIDE)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                sentinel(HOST, S2.port)
                readFrom = ReadFrom.PreferReplica
                acceptAddress { address -> address.host.toString() == HOST }
            }

            sentinel.refresh() shouldBe Outcome.Success(P)

            connector.data.single().replicas shouldBe listOf(R)
            connector.sentinels.map { peer -> peer.address } shouldBe listOf(S1, S2, S3)
        }

        test("that throws refuses every address") {
            val connector = connectorOf(FakeWorld(primary = P))
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                acceptAddress { _ -> error("A broken filter") }
            }

            sentinel.refresh().isFailure shouldBe true
            connector.data shouldBe emptyList()
        }
    }
})
