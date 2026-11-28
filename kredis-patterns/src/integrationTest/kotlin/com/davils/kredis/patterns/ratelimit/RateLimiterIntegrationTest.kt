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

package com.davils.kredis.patterns.ratelimit

import com.davils.kontinuity.core.InstanceName
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val REQUESTS: Int = 50
private const val BUCKET_PERMITS: Long = 10
private const val WINDOW_PERMITS: Long = 5
private const val STRICT_PERMITS: Long = 5
private const val LOOSE_PERMITS: Long = 1_000
private const val LOGINS: Int = 20

private fun keyOf(): String = "user-${UUID.randomUUID()}"

class RateLimiterIntegrationTest : FunSpec({
    context("a rate limiter").config(enabledIf = { Docker.isAvailable }) {
        test("lets exactly the permits of a token bucket through under concurrency") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val limit = RateLimit.TokenBucket(permits = BUCKET_PERMITS, period = 1.minutes)
                val limiters = listOf(rateLimiter(first, limit), rateLimiter(second, limit))
                val key = keyOf()

                val calls = List(REQUESTS) { index -> async { limiters[index % limiters.size].acquire(key) } }
                val outcomes = calls.awaitAll()
                val decisions = outcomes.map { outcome ->
                    outcome
                        .shouldBeInstanceOf<Outcome.Success<RateDecision>>()
                        .value
                }

                decisions.count { decision -> decision is RateDecision.Allowed } shouldBe BUCKET_PERMITS.toInt()
                val denied = decisions.filterIsInstance<RateDecision.Denied>()
                denied.all { decision -> decision.retryAfter.isPositive() } shouldBe true
                first.close()
                second.close()
            }
        }

        test("lets exactly the permits of a sliding window through under concurrency") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val limiter = rateLimiter(client, RateLimit.SlidingWindow(permits = WINDOW_PERMITS, period = 1.minutes))
                val key = keyOf()

                val decisions = List(REQUESTS) { async { limiter.acquire(key) } }.awaitAll()

                val allowed = decisions.count { outcome -> outcome.getOrNull() is RateDecision.Allowed }
                allowed shouldBe WINDOW_PERMITS.toInt()
                val denied = limiter.acquire(key, permits = 2)
                val decision = denied.shouldBeInstanceOf<Outcome.Success<RateDecision>>().value
                decision.shouldBeInstanceOf<RateDecision.Denied>().retryAfter.isPositive() shouldBe true
                client.close()
            }
        }

        test("keeps a strict limit while a loose limiter counts the same key") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val strict = rateLimiter(client, RateLimit.TokenBucket(permits = STRICT_PERMITS, period = 1.minutes))
                val loose = rateLimiter(client, RateLimit.TokenBucket(permits = LOOSE_PERMITS, period = 1.minutes))
                val key = keyOf()

                val decisions = List(LOGINS) {
                    loose.acquire(key)
                    delay(100.milliseconds)
                    strict.acquire(key)
                }

                val allowed = decisions.count { outcome -> outcome.getOrNull() is RateDecision.Allowed }
                allowed shouldBe STRICT_PERMITS.toInt()
                client.close()
            }
        }

        test("frees the permits of a sliding window once its period passed") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val limiter = rateLimiter(client, RateLimit.SlidingWindow(permits = 1, period = 300.milliseconds))
                val key = keyOf()

                limiter.acquire(key) shouldBe Outcome.Success(RateDecision.Allowed(remaining = 0))
                limiter.acquire(key).shouldBeInstanceOf<Outcome.Success<RateDecision.Denied>>()
                delay(400.milliseconds)
                limiter.acquire(key) shouldBe Outcome.Success(RateDecision.Allowed(remaining = 0))
                client.close()
            }
        }

        test("refuses calls as a stage of kontinuity once the bucket is empty") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val limiter = rateLimiter(client, RateLimit.TokenBucket(permits = 1, period = 1.minutes))
                val stage = limiter.stage(InstanceName.of("search.limit"), keyOf())

                stage.execute { "first" } shouldBe "first"
                val refused = shouldThrow<RateLimitedException> { stage.execute { "second" } }
                (refused.retryAfter ?: Duration.ZERO).isPositive() shouldBe true
                client.close()
            }
        }
    }
})
