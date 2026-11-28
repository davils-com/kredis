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
import com.davils.kredis.fixture.pki.TestPki
import com.davils.kredis.sentinel.fixture.CheckedConnector
import com.davils.kredis.sentinel.fixture.FakeWorld
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.Q
import com.davils.kredis.sentinel.fixture.R
import com.davils.kredis.sentinel.fixture.S1
import com.davils.kredis.sentinel.fixture.S2
import com.davils.kredis.sentinel.fixture.connectorOf
import com.davils.kredis.sentinel.internal.ClientConnector
import com.davils.kredis.sentinel.internal.PeerConnector
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private suspend fun configured(): SentinelConfiguration {
    val context = TestPki.shared().context()
    val builder = SentinelBuilder()
    builder.sentinel(HOST, S1.port)
    builder.sentinel(HOST, S2.port)
    builder.readFrom = ReadFrom.PreferReplica
    builder.node { tls { this.context = context } }
    builder.sentinelNode { tls { this.context = context } }
    return builder.build()
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.sentinelOf(configuration: SentinelConfiguration, connector: PeerConnector): Sentinel = Sentinel(
    configuration = configuration,
    connector = connector,
    parent = backgroundScope,
    dispatcher = UnconfinedTestDispatcher(testScheduler),
)

@OptIn(ExperimentalCoroutinesApi::class)
class SentinelAnswersTest : FunSpec({
    context("a hostile answer of a sentinel").config(coroutineTestScope = true) {
        test("that lists the primary and a replica twice builds the real client of the primary all the same") {
            val configuration = configured()
            val fake = connectorOf(FakeWorld(primary = P, replicas = listOf(P, R, R, Q)))
            val real = ClientConnector(configuration, backgroundScope, UnconfinedTestDispatcher(testScheduler))
            val sentinel = sentinelOf(configuration, CheckedConnector(fake = fake, real = real))

            sentinel.refresh() shouldBe Outcome.Success(P)
            fake.data.last().replicas shouldBe listOf(R, Q)
            sentinel.close()
        }

        test("whose client cannot be built ends in an outcome and the next sentinel is asked") {
            val configuration = configured()
            val world = FakeWorld(primary = P)
            world.announce(sentinel = S1, address = Q)
            val fake = connectorOf(world)
            val real = ClientConnector(configuration, backgroundScope, UnconfinedTestDispatcher(testScheduler))
            val sentinel = sentinelOf(configuration, CheckedConnector(fake = fake, real = real, refused = setOf(Q)))

            sentinel.refresh() shouldBe Outcome.Success(P)
            fake.sentinels.map { peer -> peer.address } shouldBe listOf(S1, S2)
            val asked = fake.sentinels.last()
            asked.commands.first() shouldBe "SENTINEL GET-MASTER-ADDR-BY-NAME"
            sentinel.close()
        }
    }
})
