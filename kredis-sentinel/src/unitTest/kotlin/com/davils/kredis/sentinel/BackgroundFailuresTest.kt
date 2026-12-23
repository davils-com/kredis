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

import com.davils.knot.failure.FailureOrigin
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.fixture.fake.ThrowingLogger
import com.davils.kredis.sentinel.fixture.BreakableConnector
import com.davils.kredis.sentinel.fixture.CheckedConnector
import com.davils.kredis.sentinel.fixture.FakeWorld
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.MASTER
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.Q
import com.davils.kredis.sentinel.fixture.R
import com.davils.kredis.sentinel.fixture.S1
import com.davils.kredis.sentinel.fixture.connectorOf
import com.davils.kredis.sentinel.fixture.read
import com.davils.kredis.sentinel.fixture.sentinelOf
import com.davils.kredis.sentinel.fixture.served
import com.davils.kredis.sentinel.internal.PeerConnector
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.time.Duration.Companion.seconds

private const val BROKEN_MAP: String = "a map that throws"
private const val BROKEN_PREDICATE: String = "a predicate that throws"
private const val DISCOVERY: String = "discovery"
private const val KEY: String = "key-4711"

private fun originOf(loop: String): FailureOrigin =
    FailureOrigin.Component(kind = "redis-sentinel-$loop", name = SentinelBuilder.DEFAULT_NAME)

private suspend fun checkReported(
    scope: TestScope,
    message: String,
    connector: PeerConnector,
    configure: SentinelBuilder.() -> Unit = {},
) {
    val logger = RecordingLogger()
    val failures = RecordingFailures(scope.backgroundScope)
    scope.sentinelOf(connector) {
        sentinel(HOST, S1.port)
        this.logger = logger
        this.failures = failures.handler
        configure()
    }
    val failure = failures.next()
    failure.origin shouldBe originOf(DISCOVERY)
    failure.cause.message shouldBe message
    logger.failuresIn(DISCOVERY).first().message shouldBe "Background work of Kredis failed unexpectedly"
}

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundFailuresTest : FunSpec({
    context("an unexpected failure of the discovery").config(coroutineTestScope = true) {
        test("in the regular lookup reaches the handler and the log, and the next lookup still runs") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val connector = BreakableConnector(connectorOf(FakeWorld(primary = P)))
            connector.isBroken = true
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                refreshInterval = 10.seconds
                this.logger = logger
                this.failures = failures.handler
            }
            val failure = failures.next()
            failure.origin shouldBe originOf(DISCOVERY)
            failure.cause.message shouldBe BreakableConnector.MESSAGE
            logger.failuresIn(DISCOVERY).size shouldBe 1
            connector.isBroken = false
            testScheduler.advanceTimeBy(11.seconds)
            sentinel.primary.value shouldBe P
        }

        test("in a lookup a failover asked for is reported and does not block the next one") {
            val logger = RecordingLogger()
            val world = FakeWorld(primary = P)
            val connector = BreakableConnector(connectorOf(world))
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                this.logger = logger
            }
            sentinel.primary.value shouldBe P
            connector.isBroken = true
            world.switches.emit("$MASTER switched")
            logger.failuresIn(DISCOVERY).size shouldBe 1
            connector.isBroken = false
            world.failover(Q)
            world.switches.emit("$MASTER switched")
            sentinel.primary.value shouldBe Q
        }

        test("in the client of the primary, a probe, the address map and the predicate is reported") {
            val fake = connectorOf(FakeWorld(primary = P, replicas = listOf(R)))
            val refusing = CheckedConnector(fake, fake, refused = setOf(P))
            val unreachable = CheckedConnector(fake, fake, isProbing = false)
            checkReported(this, "A connector that refuses this primary", refusing)
            checkReported(this, "A connector that cannot reach the replicas", unreachable) {
                readFrom = ReadFrom.Replica
            }
            checkReported(this, BROKEN_MAP, fake) { addressMap = AddressMap { error(BROKEN_MAP) } }
            checkReported(this, BROKEN_PREDICATE, fake) { acceptAddress { error(BROKEN_PREDICATE) } }
        }
    }

    context("an unexpected failure of the notifications").config(coroutineTestScope = true) {
        test("reaches the handler and the log, and the primary is still followed") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val connector = BreakableConnector(connectorOf(FakeWorld(primary = P)), isSwitching = false)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                this.logger = logger
                this.failures = failures.handler
            }
            val failure = failures.next()
            failure.origin shouldBe originOf("switches")
            failure.cause.message shouldBe BreakableConnector.MESSAGE
            logger.failuresIn("switches").size shouldBe 1
            sentinel.primary.value shouldBe P
        }
    }

    context("the log of a client of a sentinel").config(coroutineTestScope = true) {
        test("needs no event bus and names no key") {
            val logger = RecordingLogger()
            val sentinel = sentinelOf(connectorOf(FakeWorld(primary = P))) {
                sentinel(HOST, S1.port)
                this.logger = logger
            }
            sentinel.execute(read(KEY)) shouldBe served(P)
            sentinel.close()
            logger.messages shouldBe
                listOf("A primary of Redis is followed", "A client of Redis Sentinel was closed")
            logger.text shouldNotContain KEY
        }

        test("never breaks the client when the logger throws") {
            val sentinel = sentinelOf(connectorOf(FakeWorld(primary = P))) {
                sentinel(HOST, S1.port)
                logger = ThrowingLogger()
            }
            sentinel.execute(read(KEY)) shouldBe served(P)
        }
    }
})
