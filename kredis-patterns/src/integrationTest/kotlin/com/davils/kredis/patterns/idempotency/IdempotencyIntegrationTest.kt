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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.patterns.idempotency

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration.Companion.milliseconds

private const val CALLERS: Int = 20
private val RESULT: Value = Value.of("charged")

private fun keyOf(): String = "payment-${UUID.randomUUID()}"

class IdempotencyIntegrationTest : FunSpec({
    context("an idempotency store").config(enabledIf = { Docker.isAvailable }) {
        test("runs a request once while others see it in progress and replay it afterwards") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val stores = listOf(idempotencyStore(first), idempotencyStore(second))
                val key = keyOf()
                val runs = AtomicInt(0)

                val calls = List(CALLERS) { index ->
                    async {
                        stores[index % stores.size].once(key) {
                            runs.incrementAndFetch()
                            delay(200.milliseconds)
                            RESULT
                        }
                    }
                }
                val outcomes = calls.awaitAll()
                val results = outcomes.map { outcome ->
                    outcome.shouldBeInstanceOf<Outcome.Success<OnceResult>>().value
                }

                runs.load() shouldBe 1
                results.count { result -> result is OnceResult.Computed } shouldBe 1
                results.count { result -> result == OnceResult.InProgress } shouldBe CALLERS - 1
                stores[1].once(key) { Value.of("again") } shouldBe Outcome.Success(OnceResult.Replayed(RESULT))
                first.close()
                second.close()
            }
        }

        test("frees a claim whose owner gave up and one whose lease ran out") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val store = idempotencyStore(client) { lease = 300.milliseconds }
                val abandoned = keyOf()
                val expired = keyOf()

                val claim = store.claim(abandoned).shouldBeInstanceOf<Outcome.Success<Claim>>().value
                store.abandon(claim.shouldBeInstanceOf<Claim.Claimed>().ticket) shouldBe Outcome.Success(true)
                store.claim(abandoned).shouldBeInstanceOf<Outcome.Success<Claim.Claimed>>()
                val stale = store.claim(expired).shouldBeInstanceOf<Outcome.Success<Claim>>().value
                delay(400.milliseconds)
                store.claim(expired).shouldBeInstanceOf<Outcome.Success<Claim.Claimed>>()

                store.complete(stale.shouldBeInstanceOf<Claim.Claimed>().ticket, RESULT) shouldBe Outcome.Success(false)
                client.close()
            }
        }
    }
})
