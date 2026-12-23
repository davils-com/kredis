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

import com.davils.knot.failure.FailureOrigin
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.BreakableConnector
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.cluster.fixture.LOW_KEY
import com.davils.kredis.cluster.fixture.LOW_SLOT
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.served
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.fixture.fake.ThrowingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

private val ORIGIN: FailureOrigin =
    FailureOrigin.Component(kind = "redis-cluster-discovery", name = ClusterBuilder.DEFAULT_NAME)

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundFailuresTest : FunSpec({
    context("an unexpected failure of the discovery").config(coroutineTestScope = true) {
        test("in the regular refresh reaches the handler and the log, and the next refresh still runs") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val connector = BreakableConnector(connectorOf(FakeCluster(HALVES)))
            connector.isBroken = true
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                refreshInterval = 10.seconds
                this.logger = logger
                this.failures = failures.handler
            }
            val failure = failures.next()
            failure.origin shouldBe ORIGIN
            failure.cause.message shouldBe BreakableConnector.MESSAGE
            logger.failuresIn("discovery").size shouldBe 1
            connector.isBroken = false
            testScheduler.advanceTimeBy(11.seconds)
            cluster.topology.value.shards.size shouldBe 2
        }

        test("in a refresh a redirect asked for is reported and does not block the next one") {
            val logger = RecordingLogger()
            val fake = FakeCluster(HALVES)
            val connector = BreakableConnector(connectorOf(fake))
            val cluster = clusterOf(connector) {
                seed(HOST, A.port)
                refreshInterval = 1.days
                this.logger = logger
            }
            testScheduler.advanceTimeBy(2.seconds)
            connector.isBroken = true
            fake.move(LOW_SLOT, B)
            cluster.execute(get(LOW_KEY)) shouldBe served(B)
            logger.failuresIn("discovery").isEmpty() shouldBe false
            connector.isBroken = false
            fake.move(LOW_SLOT, A)
            val requests = fake.shardRequests
            cluster.execute(get(LOW_KEY)) shouldBe served(A)
            fake.shardRequests shouldBe requests + 1
        }

        test("in the address map is reported and leaves the address as it is") {
            val failures = RecordingFailures(backgroundScope)
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES))) {
                seed(HOST, A.port)
                addressMap = AddressMap { error("a map that throws") }
                this.failures = failures.handler
            }
            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
            val failure = failures.next()
            failure.origin shouldBe ORIGIN
            failure.cause.message shouldBe "a map that throws"
        }
    }

    context("the log of a cluster").config(coroutineTestScope = true) {
        test("needs no event bus and names no key") {
            val logger = RecordingLogger()
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake)) {
                seed(HOST, A.port)
                this.logger = logger
            }
            fake.move(LOW_SLOT, B)
            cluster.execute(get(LOW_KEY)) shouldBe served(B)
            cluster.close()
            logger.messages shouldContain "The topology of a Redis cluster was read"
            logger.messages shouldContain "A slot of a Redis cluster moved to another node"
            logger.messages.last() shouldBe "A client of a Redis cluster was closed"
            logger.text shouldNotContain "=$LOW_KEY"
        }

        test("never breaks the cluster when the logger throws") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES))) {
                seed(HOST, A.port)
                logger = ThrowingLogger()
            }
            cluster.execute(get(HIGH_KEY)) shouldBe served(B)
        }
    }
})
