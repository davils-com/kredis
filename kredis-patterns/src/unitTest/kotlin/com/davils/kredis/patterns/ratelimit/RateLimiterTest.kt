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
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.fixture.LOADING
import com.davils.kredis.patterns.fixture.LOADING_FAILURE
import com.davils.kredis.patterns.fixture.Recording
import com.davils.kredis.patterns.fixture.Scripted
import com.davils.kredis.patterns.fixture.argv
import com.davils.kredis.patterns.fixture.bulks
import com.davils.kredis.patterns.fixture.integers
import com.davils.kredis.patterns.internal.RateScripts
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val USER: String = "user-7"
private val BUCKET: RateLimit = RateLimit.TokenBucket(permits = 10, period = 1.seconds)
private val WINDOW: RateLimit = RateLimit.SlidingWindow(permits = 5, period = 1.minutes)
private const val BUCKET_KEY: String = "kredis:rate:bucket:10:1000000:$USER"
private val STAGE: InstanceName = InstanceName.of("search.limit")

private fun codesOf(outcome: Outcome<RateDecision, ClientFailure>): List<String> {
    val failure = outcome.shouldBeInstanceOf<Outcome.Failure<ClientFailure>>().failure as ClientFailure.Invalid
    return failure.report.violations.map { violation -> violation.code.value }
}

private fun configurationCodesOf(limit: RateLimit, configure: RateLimiterBuilder.() -> Unit = {}): List<String> {
    val builder = RateLimiterBuilder(limit)
    builder.configure()
    return builder.validate().violations.map { violation -> violation.code.value }
}

private fun decision(isAllowed: Boolean, remaining: Long, wait: Long): Reply {
    val flag = 1L.takeIf { isAllowed } ?: 0L
    return integers(flag, remaining, wait)
}

@OptIn(ExperimentalAtomicApi::class)
class RateLimiterTest : FunSpec({
    context("a token bucket").config(coroutineTestScope = true) {
        test("allows a request and reports what is left") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = true, remaining = 9, wait = 0) }
            val limiter = rateLimiter(scripted.commands, BUCKET)

            limiter.acquire(USER) shouldBe Outcome.Success(RateDecision.Allowed(remaining = 9))
            val call = scripted.calls(RateScripts.tokenBucket).single()
            call.keys shouldBe listOf(BUCKET_KEY)
            call.argv shouldBe listOf("10", "1000000", "1")
        }

        test("denies a request and says when to ask again") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = false, remaining = 0, wait = 250_000) }
            val limiter = rateLimiter(scripted.commands, BUCKET)

            limiter.acquire(USER, permits = 3) shouldBe Outcome.Success(RateDecision.Denied(250.milliseconds))
        }
    }

    context("a sliding window").config(coroutineTestScope = true) {
        test("adds the request under a member of its own") {
            val scripted = Scripted()
            scripted.on(RateScripts.slidingWindow) { decision(isAllowed = true, remaining = 4, wait = 0) }
            val limiter = rateLimiter(scripted.commands, WINDOW) { prefix = "api:" }

            limiter.acquire(USER) shouldBe Outcome.Success(RateDecision.Allowed(remaining = 4))
            limiter.acquire(USER)
            val calls = scripted.calls(RateScripts.slidingWindow)
            calls.first().keys shouldBe listOf("api:window:5:60000000:$USER")
            val (first, second) = calls
            first.argv.dropLast(1) shouldBe listOf("5", "60000000", "1")
            first.argv.last() shouldMatch Regex("[0-9a-f]{32}")
            (first.argv.last() == second.argv.last()) shouldBe false
        }
    }

    context("keys").config(coroutineTestScope = true) {
        test("keep limiters with different limits on one key apart and share equal limits") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = true, remaining = 0, wait = 0) }
            scripted.on(RateScripts.slidingWindow) { decision(isAllowed = true, remaining = 0, wait = 0) }
            val limits = listOf(
                BUCKET,
                RateLimit.TokenBucket(permits = 10, period = 1.seconds),
                RateLimit.TokenBucket(permits = 1_000, period = 1.seconds),
                RateLimit.TokenBucket(permits = 10, period = 2.seconds),
                RateLimit.SlidingWindow(permits = 10, period = 1.seconds),
            )

            limits.forEach { limit -> rateLimiter(scripted.commands, limit).acquire(USER) }

            val keys = scripted.recorded.map { command -> command.keys.single() }
            keys shouldBe listOf(
                BUCKET_KEY,
                BUCKET_KEY,
                "kredis:rate:bucket:1000:1000000:$USER",
                "kredis:rate:bucket:10:2000000:$USER",
                "kredis:rate:window:10:1000000:$USER",
            )
        }

        test("leave the hash tag of the key in charge of the slot") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = true, remaining = 0, wait = 0) }

            rateLimiter(scripted.commands, BUCKET).acquire("{tenant}:user-7")

            val call = scripted.recorded.single()
            val key = call.keys.single()
            val tagged = key.substringAfter("{")
            key shouldBe "kredis:rate:bucket:10:1000000:{tenant}:user-7"
            tagged.substringBefore("}") shouldBe "tenant"
        }
    }

    context("failures").config(coroutineTestScope = true) {
        test("refuse a key or a count of permits out of their bounds without asking Redis") {
            val scripted = Scripted()
            val limiter = rateLimiter(scripted.commands, BUCKET)

            codesOf(limiter.acquire("")) shouldBe listOf(ViolationCodes.INVALID_KEY.value)
            codesOf(limiter.acquire("a".repeat(Limits.MAX_KEY_LENGTH + 1))) shouldBe
                listOf(ViolationCodes.INVALID_KEY.value)
            codesOf(limiter.acquire("$USER\uD800")) shouldBe listOf(ViolationCodes.INVALID_KEY.value)
            codesOf(limiter.acquire("\uDC00$USER")) shouldBe listOf(ViolationCodes.INVALID_KEY.value)
            codesOf(limiter.acquire(USER, permits = 0)) shouldBe listOf(ViolationCodes.INVALID_PERMITS.value)
            codesOf(limiter.acquire(USER, permits = 11)) shouldBe listOf(ViolationCodes.INVALID_PERMITS.value)
            scripted.calls shouldBe 0
        }

        test("accept a key and a count of permits at their bounds") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = true, remaining = 0, wait = 0) }
            val limiter = rateLimiter(scripted.commands, BUCKET)

            limiter.acquire("a".repeat(Limits.MAX_KEY_LENGTH), permits = 10) shouldBe
                Outcome.Success(RateDecision.Allowed(remaining = 0))
        }

        test("hand on what Redis answered and count it") {
            val recording = Recording(backgroundScope)
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { LOADING }
            val limiter = rateLimiter(scripted.commands, BUCKET) { meters = recording.meters }

            limiter.acquire(USER) shouldBe Outcome.Failure(LOADING_FAILURE)
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = true, remaining = 1, wait = 0) }
            limiter.acquire(USER)
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = false, remaining = 0, wait = 1) }
            limiter.acquire(USER)

            recording.counted("rate-limit:failed") shouldBe 1
            recording.counted("rate-limit:allowed") shouldBe 1
            recording.counted("rate-limit:denied") shouldBe 1
        }

        test("reject an answer of another shape") {
            val scripted = Scripted()
            val limiter = rateLimiter(scripted.commands, BUCKET)
            scripted.on(RateScripts.tokenBucket) { integers(1, 2) }
            val short = limiter.acquire(USER)
            scripted.on(RateScripts.tokenBucket) { bulks("1", "2", "3") }
            val texts = limiter.acquire(USER)
            scripted.on(RateScripts.tokenBucket) { Reply.Integer(1) }
            val scalar = limiter.acquire(USER)

            listOf(short, texts, scalar).forEach { outcome ->
                outcome
                    .shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
                    .failure
                    .shouldBeInstanceOf<ClientFailure.Decode>()
            }
        }
    }

    context("configuration").config(coroutineTestScope = true) {
        test("keeps the limit under the default prefix") {
            val limiter = rateLimiter(Scripted().commands, BUCKET)

            limiter.configuration.prefix shouldBe RateLimiterBuilder.DEFAULT_PREFIX
            limiter.configuration.limit shouldBe BUCKET
            limiter.configuration.meters shouldBe null
            limiter.configuration.events shouldBe null
            limiter.toString() shouldBe "RateLimiter(kredis:rate:, TokenBucket(10 per 1s))"
            limiter.configuration.toString() shouldBe
                "RateLimiterConfiguration(prefix=kredis:rate:, limit=TokenBucket(10 per 1s))"
        }

        test("reports every problem at once") {
            configurationCodesOf(RateLimit.TokenBucket(permits = 0, period = Duration.ZERO)) { prefix = "" } shouldBe
                listOf(
                    ViolationCodes.INVALID_PREFIX.value,
                    ViolationCodes.INVALID_PERMITS.value,
                    ViolationCodes.INVALID_PERIOD.value,
                )
        }

        test("bounds the permits of each limit") {
            configurationCodesOf(RateLimit.TokenBucket(Limits.MAX_PERMITS, 1.seconds)) shouldBe emptyList()
            configurationCodesOf(RateLimit.TokenBucket(Limits.MAX_PERMITS + 1, 1.seconds)) shouldBe
                listOf(ViolationCodes.INVALID_PERMITS.value)
            configurationCodesOf(RateLimit.SlidingWindow(Limits.MAX_WINDOW_PERMITS, 1.seconds)) shouldBe emptyList()
            configurationCodesOf(RateLimit.SlidingWindow(Limits.MAX_WINDOW_PERMITS + 1, 1.seconds)) shouldBe
                listOf(ViolationCodes.INVALID_PERMITS.value)
            configurationCodesOf(RateLimit.SlidingWindow(1, Limits.MAX_DURATION + 1.milliseconds)) shouldBe
                listOf(ViolationCodes.INVALID_PERIOD.value)
        }

        test("throws from the factory and closes the builder") {
            shouldThrow<ValidationException> { rateLimiter(Scripted().commands, RateLimit.TokenBucket(0, 1.seconds)) }
            val builder = RateLimiterBuilder(BUCKET)
            builder.build()

            shouldThrow<IllegalStateException> { builder.prefix = "late:" }
            shouldThrow<IllegalStateException> { builder.meters = null }
            shouldThrow<IllegalStateException> { builder.events = null }
        }
    }

    context("a stage of kontinuity").config(coroutineTestScope = true) {
        test("runs a call whose permits are allowed") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = true, remaining = 9, wait = 0) }
            val stage = rateLimiter(scripted.commands, BUCKET).stage(STAGE, USER, permits = 2)

            stage.execute { "done" } shouldBe "done"
            stage.name shouldBe STAGE
            stage.kind shouldBe ResilienceKind.RateLimiter
            stage.key shouldBe USER
            stage.permits shouldBe 2
            stage.toString() shouldBe "LimiterStage(search.limit, permits=2)"
            val call = scripted.calls(RateScripts.tokenBucket).single()
            call.argv.last() shouldBe "2"
        }

        test("refuses a denied call without running it") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { decision(isAllowed = false, remaining = 0, wait = 1_000_000) }
            val runs = AtomicInt(0)

            val refused = shouldThrow<RateLimitedException> {
                val stage = rateLimiter(scripted.commands, BUCKET).stage(STAGE, USER)
                stage.execute { runs += 1 }
            }

            refused.retryAfter shouldBe 1.seconds
            refused.failure shouldBe null
            refused.instance shouldBe STAGE
            refused.kind shouldBe ResilienceKind.RateLimiter
            refused.message.orEmpty() shouldNotContain USER
            runs.load() shouldBe 0
        }

        test("fails closed when Redis cannot decide") {
            val scripted = Scripted()
            scripted.on(RateScripts.tokenBucket) { LOADING }

            val refused = shouldThrow<RateLimitedException> {
                val stage = rateLimiter(scripted.commands, BUCKET).stage(STAGE, USER)
                stage.execute { "never" }
            }

            refused.retryAfter shouldBe null
            refused.failure shouldBe LOADING_FAILURE
        }
    }

    context("limits and decisions").config(coroutineTestScope = true) {
        test("equal limits and decisions of the same kind and numbers") {
            RateLimit.TokenBucket(1, 1.seconds) shouldBe RateLimit.TokenBucket(1, 1.seconds)
            listOf(
                RateLimit.TokenBucket(2, 1.seconds),
                RateLimit.TokenBucket(1, 2.seconds),
                RateLimit.SlidingWindow(1, 1.seconds),
            ).forEach { other -> (RateLimit.TokenBucket(1, 1.seconds) == other) shouldBe false }
            listOf(
                RateLimit.SlidingWindow(2, 1.seconds),
                RateLimit.SlidingWindow(1, 2.seconds),
                RateLimit.TokenBucket(1, 1.seconds),
            ).forEach { other -> (RateLimit.SlidingWindow(1, 1.seconds) == other) shouldBe false }
            RateLimit.SlidingWindow(1, 1.seconds).hashCode() shouldBe RateLimit.SlidingWindow(1, 1.seconds).hashCode()
            RateLimit.TokenBucket(1, 1.seconds).hashCode() shouldBe RateLimit.TokenBucket(1, 1.seconds).hashCode()
            RateLimit.SlidingWindow(1, 1.seconds).toString() shouldBe "SlidingWindow(1 per 1s)"
            val decisions = listOf(RateDecision.Allowed(remaining = 1), RateDecision.Denied(1.seconds))
            decisions shouldContainExactlyInAnyOrder listOf(
                RateDecision.Denied(1.seconds),
                RateDecision.Allowed(remaining = 1),
            )
            (RateDecision.Allowed(remaining = 1) == RateDecision.Allowed(remaining = 2)) shouldBe false
            RateDecision.Allowed(remaining = 1).equals(RateDecision.Denied(1.seconds)) shouldBe false
            (RateDecision.Denied(1.seconds) == RateDecision.Denied(2.seconds)) shouldBe false
            RateDecision.Denied(1.seconds).equals(RateDecision.Allowed(remaining = 1)) shouldBe false
            RateDecision.Allowed(remaining = 1).hashCode() shouldBe RateDecision.Allowed(remaining = 1).hashCode()
            RateDecision.Denied(1.seconds).hashCode() shouldBe RateDecision.Denied(1.seconds).hashCode()
            RateDecision.Allowed(remaining = 1).toString() shouldBe "Allowed(remaining=1)"
            RateDecision.Denied(1.seconds).toString() shouldBe "Denied(retryAfter=1s)"
        }
    }
})
