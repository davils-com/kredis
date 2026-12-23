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

package com.davils.kredis.patterns.idempotency

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.fixture.LOADING
import com.davils.kredis.patterns.fixture.LOADING_FAILURE
import com.davils.kredis.patterns.fixture.Recording
import com.davils.kredis.patterns.fixture.Scripted
import com.davils.kredis.patterns.fixture.argv
import com.davils.kredis.patterns.fixture.bulks
import com.davils.kredis.patterns.fixture.checkEquality
import com.davils.kredis.patterns.fixture.integers
import com.davils.kredis.patterns.internal.IdempotencyScripts
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val REQUEST: String = "payment-42"
private const val RESULT: String = "charged"
private const val TOKEN: String = "token"
private const val OTHER: String = "other"
private val RESULT_VALUE: Value = Value.of(RESULT)

private suspend fun scriptedStore(claim: Reply, stored: Reply = Reply.Integer(1)): Scripted {
    val scripted = Scripted()
    scripted.on(IdempotencyScripts.claim) { claim }
    scripted.on(IdempotencyScripts.complete) { stored }
    scripted.on(IdempotencyScripts.abandon) { Reply.Integer(1) }
    return scripted
}

private fun codesOf(configure: IdempotencyBuilder.() -> Unit): List<String> {
    val builder = IdempotencyBuilder()
    builder.configure()
    return builder.validate().violations.map { violation -> violation.code.value }
}

@OptIn(ExperimentalAtomicApi::class)
class IdempotencyStoreTest : FunSpec({
    context("claim").config(coroutineTestScope = true) {
        test("hands out a ticket for a new request") {
            val scripted = scriptedStore(bulks("0", ""))
            val store = idempotencyStore(scripted.commands)

            val claim = store.claim(REQUEST).shouldBeInstanceOf<Outcome.Success<Claim>>().value
            val ticket = claim.shouldBeInstanceOf<Claim.Claimed>().ticket

            ticket.key shouldBe REQUEST
            val call = scripted.calls(IdempotencyScripts.claim).single()
            call.keys shouldBe listOf("kredis:idempotency:$REQUEST")
            call.argv shouldBe listOf(ticket.token, "30000")
        }

        test("reports a request in progress and a completed one") {
            idempotencyStore(scriptedStore(bulks("1", "")).commands).claim(REQUEST) shouldBe
                Outcome.Success(Claim.InProgress)
            idempotencyStore(scriptedStore(bulks("2", RESULT)).commands).claim(REQUEST) shouldBe
                Outcome.Success(Claim.Completed(RESULT_VALUE))
        }

        test("rejects an unknown answer and hands on a failure") {
            val unknown = idempotencyStore(scriptedStore(bulks("9", "")).commands).claim(REQUEST)
            val shapeless = idempotencyStore(scriptedStore(integers(0)).commands).claim(REQUEST)

            unknown
                .shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
                .failure
                .shouldBeInstanceOf<ClientFailure.Decode>()
            shapeless
                .shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
                .failure
                .shouldBeInstanceOf<ClientFailure.Decode>()
            idempotencyStore(scriptedStore(LOADING).commands).claim(REQUEST) shouldBe Outcome.Failure(LOADING_FAILURE)
        }

        test("refuses a key out of its bounds without asking Redis") {
            val scripted = scriptedStore(bulks("0", ""))
            val store = idempotencyStore(scripted.commands)

            val refused = store.claim("").shouldBeInstanceOf<Outcome.Failure<ClientFailure>>().failure
            store.claim("a".repeat(Limits.MAX_KEY_LENGTH + 1)).shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
            store.once("") { RESULT_VALUE }.shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
            store.claim("a".repeat(Limits.MAX_KEY_LENGTH)).shouldBeInstanceOf<Outcome.Success<Claim>>()

            (refused as ClientFailure.Invalid).report.violations.map { violation -> violation.code.value } shouldBe
                listOf(ViolationCodes.INVALID_KEY.value)
            scripted.calls shouldBe 1
        }

        test("refuses a key with an unpaired surrogate without asking Redis") {
            val scripted = scriptedStore(bulks("0", ""))
            val store = idempotencyStore(scripted.commands)

            val refused = store.claim("order-\uD800").shouldBeInstanceOf<Outcome.Failure<ClientFailure>>().failure
            store.claim("order-\uDC00").shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
            store.claim("{tenant}:order-\uD83D\uDE00").shouldBeInstanceOf<Outcome.Success<Claim>>()

            (refused as ClientFailure.Invalid).report.violations.map { violation -> violation.code.value } shouldBe
                listOf(ViolationCodes.INVALID_KEY.value)
            scripted.calls shouldBe 1
        }

        test("counts every outcome") {
            val recording = Recording(backgroundScope)
            listOf(bulks("0", ""), bulks("1", ""), bulks("2", RESULT), LOADING).forEach { reply ->
                idempotencyStore(scriptedStore(reply).commands) { meters = recording.meters }.claim(REQUEST)
            }

            listOf("claimed", "in-progress", "completed", "failed").forEach { outcome ->
                recording.counted("idempotency:$outcome") shouldBe 1
            }
        }
    }

    context("complete and abandon").config(coroutineTestScope = true) {
        test("send the token of the ticket") {
            val scripted = scriptedStore(bulks("0", ""))
            val store = idempotencyStore(scripted.commands) { retention = 2.days }
            val ticket = (store.claim(REQUEST) as Outcome.Success).value.shouldBeInstanceOf<Claim.Claimed>().ticket

            store.complete(ticket, RESULT_VALUE) shouldBe Outcome.Success(true)
            store.abandon(ticket) shouldBe Outcome.Success(true)

            scripted.argv(IdempotencyScripts.complete) shouldBe
                listOf(ticket.token, RESULT, "172800000")
            scripted.argv(IdempotencyScripts.abandon) shouldBe listOf(ticket.token)
        }
    }

    context("once").config(coroutineTestScope = true) {
        test("computes a new request and stores it without abandoning the claim") {
            val scripted = scriptedStore(bulks("0", ""))
            val runs = AtomicInt(0)

            val done = idempotencyStore(scripted.commands).once(REQUEST) {
                runs += 1
                RESULT_VALUE
            }

            done shouldBe Outcome.Success(OnceResult.Computed(RESULT_VALUE))
            runs.load() shouldBe 1
            scripted.calls(IdempotencyScripts.abandon).size shouldBe 0
        }

        test("replays a completed request and reports the others") {
            val runs = AtomicInt(0)
            val block: suspend () -> Value = {
                runs += 1
                RESULT_VALUE
            }

            idempotencyStore(scriptedStore(bulks("2", RESULT)).commands).once(REQUEST, block) shouldBe
                Outcome.Success(OnceResult.Replayed(RESULT_VALUE))
            idempotencyStore(scriptedStore(bulks("1", "")).commands).once(REQUEST, block) shouldBe
                Outcome.Success(OnceResult.InProgress)
            idempotencyStore(scriptedStore(LOADING).commands).once(REQUEST, block) shouldBe
                Outcome.Failure(LOADING_FAILURE)
            runs.load() shouldBe 0
        }

        test("abandons and reports a result that could not be stored") {
            val recording = Recording(backgroundScope)
            val overtaken = scriptedStore(bulks("0", ""), stored = Reply.Integer(0))
            val failing = scriptedStore(bulks("0", ""), stored = LOADING)

            idempotencyStore(overtaken.commands) { events = recording.bus }.once(REQUEST) { RESULT_VALUE } shouldBe
                Outcome.Success(OnceResult.Computed(RESULT_VALUE))
            idempotencyStore(failing.commands) { events = recording.bus }.once(REQUEST) { RESULT_VALUE } shouldBe
                Outcome.Success(OnceResult.Computed(RESULT_VALUE))

            overtaken.calls(IdempotencyScripts.abandon).size shouldBe 1
            failing.calls(IdempotencyScripts.abandon).size shouldBe 1
            recording.events(count = 2) shouldBe listOf(
                PatternEvent.ResultUnstored(IdempotencyBuilder.DEFAULT_PREFIX, null),
                PatternEvent.ResultUnstored(IdempotencyBuilder.DEFAULT_PREFIX, LOADING_FAILURE),
            )
        }

        test("abandons the claim and throws on what the block throws") {
            val scripted = scriptedStore(bulks("0", ""))

            shouldThrow<IllegalStateException> {
                idempotencyStore(scripted.commands).once(REQUEST) { error("broken") }
            }
            scripted.calls(IdempotencyScripts.abandon).size shouldBe 1
            scripted.calls(IdempotencyScripts.complete).size shouldBe 0
        }
    }

    context("configuration").config(coroutineTestScope = true) {
        test("holds a claim for half a minute and keeps a result for a day") {
            val store = idempotencyStore(Scripted().commands)

            store.configuration.lease shouldBe 30.seconds
            store.configuration.retention shouldBe 1.days
            store.configuration.meters shouldBe null
            store.configuration.events shouldBe null
            store.toString() shouldBe "IdempotencyStore(kredis:idempotency:)"
            store.configuration.toString() shouldBe
                "IdempotencyConfiguration(prefix=kredis:idempotency:, lease=30s, retention=1d)"
        }

        test("reports every problem at once") {
            codesOf {
                prefix = "{x}"
                lease = Duration.ZERO
                retention = Limits.MAX_DURATION + 1.milliseconds
            } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_PREFIX.value,
                ViolationCodes.INVALID_LEASE_TIME.value,
                ViolationCodes.INVALID_RETENTION.value,
            )
            codesOf { retention = Limits.MAX_DURATION } shouldBe emptyList()
        }

        test("throws from the factory and closes the builder") {
            shouldThrow<ValidationException> { idempotencyStore(Scripted().commands) { lease = Duration.ZERO } }
            val builder = IdempotencyBuilder()
            builder.build()

            shouldThrow<IllegalStateException> { builder.prefix = "late:" }
            shouldThrow<IllegalStateException> { builder.lease = 1.seconds }
            shouldThrow<IllegalStateException> { builder.retention = 1.seconds }
            shouldThrow<IllegalStateException> { builder.meters = null }
            shouldThrow<IllegalStateException> { builder.events = null }
            shouldThrow<IllegalStateException> { builder.logger = Logger.None }
        }
    }

    context("claims, tickets and results").config(coroutineTestScope = true) {
        test("equal values of the same kind and content and show no key, token or value") {
            val ticket = Ticket(key = REQUEST, token = TOKEN)
            checkEquality(
                { Ticket(key = REQUEST, token = TOKEN) },
                Ticket(key = OTHER, token = TOKEN),
                Ticket(key = REQUEST, token = OTHER),
            )
            checkEquality({ Claim.Claimed(ticket) }, Claim.Claimed(Ticket(key = OTHER, token = TOKEN)))
            checkEquality({ Claim.Completed(RESULT_VALUE) }, Claim.Completed(Value.of(OTHER)))
            checkEquality({ OnceResult.Computed(RESULT_VALUE) }, OnceResult.Computed(Value.of(OTHER)))
            checkEquality({ OnceResult.Replayed(RESULT_VALUE) }, OnceResult.Replayed(Value.of(OTHER)))

            ticket.toString() shouldBe "Ticket"
            Claim.Claimed(ticket).toString() shouldBe "Claimed"
            Claim.Completed(RESULT_VALUE).toString() shouldBe "Completed(Value(7 bytes))"
            Claim.InProgress.toString() shouldBe "InProgress"
            OnceResult.InProgress.toString() shouldBe "InProgress"
            OnceResult.Computed(RESULT_VALUE).toString() shouldBe "Computed(Value(7 bytes))"
            OnceResult.Replayed(RESULT_VALUE).toString() shouldBe "Replayed(Value(7 bytes))"
        }
    }
})
