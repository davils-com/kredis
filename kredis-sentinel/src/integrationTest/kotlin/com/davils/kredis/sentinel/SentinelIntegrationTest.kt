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

package com.davils.kredis.sentinel

import com.davils.kollect.core.health.Health
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Readiness
import com.davils.kredis.fixture.server.Servers
import com.davils.kredis.sentinel.fixture.address
import com.davils.kredis.sentinel.fixture.get
import com.davils.kredis.sentinel.fixture.popped
import com.davils.kredis.sentinel.fixture.set
import com.davils.kredis.sentinel.fixture.withSentinel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val VALUE: String = "value"
private const val CHANGED: String = "changed"
private const val FOUND: String = "found"

class SentinelIntegrationTest : FunSpec({
    context("a primary with a replica and three sentinels").config(enabledIf = { Docker.isAvailable }) {
        test("finds the primary and runs commands, pipelines, transactions and exclusive scopes on it") {
            val servers = Servers.sentinel()
            withSentinel(servers) { sentinel ->
                sentinel.refresh() shouldBe Outcome.Success(servers.primary.address())

                sentinel.execute(set(key = FOUND, value = VALUE)) shouldBe Outcome.Success(Unit)
                val piped = sentinel.pipeline { queue(get(FOUND)) }
                val committed = sentinel.transaction { commit { queue(set(key = FOUND, value = CHANGED)) } }
                val popped = sentinel.exclusive { block(popped("queue", 1.seconds)) }

                piped.getOrNull()?.result shouldBe Outcome.Success(VALUE)
                committed.getOrNull()?.let { result -> result is TransactionResult.Committed } shouldBe true
                popped shouldBe Outcome.Success(Outcome.Success(null))
                sentinel.block(popped("queue", 1.seconds)) shouldBe Outcome.Success(null)
                sentinel.execute(get(FOUND)) shouldBe Outcome.Success(CHANGED)
                sentinel.primary.value shouldBe servers.primary.address()
                sentinel.toString() shouldContain "3 sentinels"
                sentinel.check() shouldBe Health.Up
                val client = sentinel.client().getOrNull()
                client?.execute(get(FOUND)) shouldBe Outcome.Success(CHANGED)
            }
        }

        test("reads from the replicas the sentinels report") {
            val servers = Servers.sentinel()
            withSentinel(servers, { readFrom = ReadFrom.Replica }) { sentinel ->
                sentinel.execute(set(key = "replicated", value = VALUE)) shouldBe Outcome.Success(Unit)

                Readiness.awaitUntil { sentinel.execute(get("replicated")) == Outcome.Success(VALUE) }
            }
        }

        test("follows the new primary that a failover announces") {
            val servers = Servers.sentinel()
            val recorder = EventRecorder<SentinelEvent>()
            coroutineScope {
                val bus = testEventBus(this) { topic(SentinelEvent.TOPIC) }
                bus[SentinelEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
                withSentinel(servers, {
                    events = bus
                    refreshInterval = 10.minutes
                }) { sentinel ->
                    sentinel.refresh()
                    val previous = sentinel.primary.value

                    servers.failover()
                    Readiness.awaitUntil { sentinel.primary.value != previous }

                    sentinel.primary.value shouldBe servers.primary.address()
                    sentinel.execute(set(key = "moved", value = VALUE)) shouldBe Outcome.Success(Unit)
                    recorder.payloads.map { event -> event::class } shouldContain SentinelEvent.Switched::class
                }
                bus.close()
            }
        }

        test("sends a write that the old primary refused once more to the new one") {
            val servers = Servers.sentinel()
            val configure: SentinelBuilder.() -> Unit = {
                refreshInterval = 10.minutes
                sentinelNode {
                    tls { isDisabled = true }
                    protocol = Protocol.Resp2
                }
            }
            withSentinel(servers, configure) { sentinel ->
                sentinel.refresh()
                val previous = sentinel.primary.value

                servers.failover()

                sentinel.execute(set(key = "retried", value = VALUE)) shouldBe Outcome.Success(Unit)
                sentinel.primary.value shouldNotBe previous
                sentinel.primary.value shouldBe servers.primary.address()
            }
        }
    }
})
