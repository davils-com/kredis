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

package com.davils.kredis.sentinel.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.redis
import com.davils.kredis.sentinel.Sentinel
import com.davils.kredis.sentinel.SentinelBuilder
import com.davils.kredis.sentinel.SentinelConfiguration
import com.davils.kredis.sentinel.fixture.FakeConnector
import com.davils.kredis.sentinel.fixture.FakeWorld
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.MASTER
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.Q
import com.davils.kredis.sentinel.fixture.S1
import com.davils.kredis.sentinel.fixture.S2
import com.davils.kredis.sentinel.fixture.connectorOf
import com.davils.kredis.sentinel.fixture.read
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private fun configured(): SentinelConfiguration {
    val builder = SentinelBuilder()
    builder.sentinel(HOST, S1.port)
    builder.sentinel(HOST, S2.port)
    return builder.build()
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.queuedSentinelOf(connector: FakeConnector): Sentinel = Sentinel(
    configuration = configured(),
    connector = connector,
    parent = backgroundScope,
    dispatcher = StandardTestDispatcher(testScheduler),
)

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoveryTest : FunSpec({
    context("a closed discovery").config(coroutineTestScope = true) {
        test("closes the sentinels and the primary client that a lookup builds after the close") {
            val connector = connectorOf(FakeWorld(primary = P))
            val configuration = configured()
            val discovery = Discovery(
                configuration = configuration,
                connector = connector,
                telemetry = Telemetry(configuration),
                scope = backgroundScope,
            )
            connector.sentinels.size shouldBe 2

            discovery.close()
            discovery.resolve()

            connector.sentinels.all { peer -> peer.isClosed } shouldBe true
            connector.data.all { peer -> peer.isClosed } shouldBe true
            connector.data.size shouldBe 1
            discovery.followed shouldBe null
        }

        test("still retires the previous primary client when it closes before the retirement could start") {
            val world = FakeWorld(primary = P)
            val connector = connectorOf(world)
            val sentinel = queuedSentinelOf(connector)
            sentinel.refresh()

            world.failover(Q)
            sentinel.refresh()
            sentinel.close()

            connector.data.map { peer -> peer.primary } shouldBe listOf(P, Q)
            connector.data.first().isRetired shouldBe true
            connector.data.all { peer -> peer.isClosed } shouldBe true
        }
    }

    context("a retired primary client").config(coroutineTestScope = true) {
        test("is closed even when its retirement is cancelled") {
            val client = redis(backgroundScope, UnconfinedTestDispatcher(testScheduler)) { tls { isDisabled = true } }
            val peer = ClientDataPeer(primary = P, replicas = emptyList(), client = client)
            val cancelled = CoroutineScope(Job().also(Job::cancel))

            cancelled.launch(start = CoroutineStart.UNDISPATCHED) { peer.retire() }

            client.execute(read(MASTER)) shouldBe Outcome.Failure(ClientFailure.Closed)
        }
    }
})
