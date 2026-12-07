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

package com.davils.kredis.patterns.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.fixture.LOADING
import com.davils.kredis.patterns.fixture.LOADING_FAILURE
import com.davils.kredis.patterns.fixture.Recording
import com.davils.kredis.patterns.fixture.since
import com.davils.kredis.patterns.internal.LockScripts
import com.davils.kredis.patterns.lock.fixture.LockStore
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ORDERS: String = "orders"
private const val TOKEN_LENGTH: Int = 32
private const val RENEWALS: Int = 10

private fun violationCodesOf(failure: LockFailure): List<String> {
    val cause = (failure as LockFailure.Failed).cause as ClientFailure.Invalid
    return cause.report.violations.map { violation -> violation.code.value }
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
class LocksTest : FunSpec({
    context("acquire").config(coroutineTestScope = true) {
        test("grants a lease with a growing fence under hash-tagged keys") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks()

            val first = locks.acquire(ORDERS).shouldBeInstanceOf<Outcome.Success<Lease>>().value
            first.release() shouldBe Outcome.Success(true)
            val second = locks.acquire(ORDERS).shouldBeInstanceOf<Outcome.Success<Lease>>().value

            first.fence shouldBe 1
            second.fence shouldBe 2
            second.name shouldBe ORDERS
            second.leaseTime shouldBe LocksBuilder.DEFAULT_LEASE_TIME
            store.scripted
                .calls(LockScripts.acquire)
                .first()
                .keys shouldBe
                listOf("kredis:lock:{orders}", "kredis:lock:{orders}:fence")
            store.holder(ORDERS) shouldBe second.token
            first.token.length shouldBe TOKEN_LENGTH
        }

        test("reports a lock held by another owner without waiting") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ORDERS, 10.seconds)

            store.locks().acquire(ORDERS) shouldBe Outcome.Failure(LockFailure.Busy)
            testScheduler.since(start) shouldBe 0.milliseconds
        }

        test("reports a failure of Redis") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.acquisitions = LOADING

            store.locks().acquire(ORDERS) shouldBe Outcome.Failure(LockFailure.Failed(LOADING_FAILURE))
        }

        test("refuses an empty name and one past the limit without asking Redis") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks()

            val empty = locks.acquire("").shouldBeInstanceOf<Outcome.Failure<LockFailure>>().failure
            val long = locks.acquire("a".repeat(Limits.MAX_KEY_LENGTH + 1))
            val longest = locks.acquire("a".repeat(Limits.MAX_KEY_LENGTH))

            violationCodesOf(empty) shouldBe listOf(ViolationCodes.INVALID_LOCK_NAME.value)
            violationCodesOf(long.shouldBeInstanceOf<Outcome.Failure<LockFailure>>().failure) shouldBe
                listOf(ViolationCodes.INVALID_LOCK_NAME.value)
            longest.shouldBeInstanceOf<Outcome.Success<Lease>>()
            store.scripted.recorded.size shouldBe 1
        }

        test("refuses names with braces or unpaired surrogates without asking Redis") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks()

            listOf("}orders", "or{ders}", "orders\uD800", "\uDC00orders").forEach { name ->
                val refused = locks.acquire(name).shouldBeInstanceOf<Outcome.Failure<LockFailure>>().failure
                violationCodesOf(refused) shouldBe listOf(ViolationCodes.INVALID_LOCK_NAME.value)
            }
            store.scripted.recorded.size shouldBe 0
        }

        test("waits until the lease of the holder ends") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ORDERS, 2_500.milliseconds)

            val acquired = store.locks { retryInterval = 10.seconds }.acquire(ORDERS, wait = 5.seconds)

            acquired.shouldBeInstanceOf<Outcome.Success<Lease>>()
            testScheduler.since(start) shouldBe 2_500.milliseconds
        }

        test("gives up once the wait is over") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ORDERS, 1.minutes)

            store.locks().acquire(ORDERS, wait = 3.seconds) shouldBe Outcome.Failure(LockFailure.Busy)
            testScheduler.since(start) shouldBe 3_000.milliseconds
        }

        test("asks again after the retry interval for a lock without expiry") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            store.holdForever(ORDERS)
            val acquiring = async { store.locks { retryInterval = 200.milliseconds }.acquire(ORDERS, 1.seconds) }
            testScheduler.advanceTimeBy(500.milliseconds)
            store.free(ORDERS)

            acquiring.await().shouldBeInstanceOf<Outcome.Success<Lease>>()
            testScheduler.since(start) shouldBe 600.milliseconds
        }

        test("asks again as soon as the holder releases the lock") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ORDERS, 1.minutes)
            val acquiring = async { store.locks().acquire(ORDERS, wait = 30.seconds) }
            testScheduler.advanceTimeBy(300.milliseconds)
            store.free(ORDERS)
            store.signals.release(LockStore.channelOf(ORDERS))

            acquiring.await().shouldBeInstanceOf<Outcome.Success<Lease>>()
            testScheduler.since(start) shouldBe 300.milliseconds
            store.signals.listened shouldBe listOf(LockStore.channelOf(ORDERS))
        }

        test("counts every outcome") {
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks { meters = recording.meters }
            locks.acquire(ORDERS)
            locks.acquire(ORDERS)
            store.acquisitions = LOADING
            locks.acquire(ORDERS)

            recording.counted("lock:acquired") shouldBe 1
            recording.counted("lock:busy") shouldBe 1
            recording.counted("lock:failed") shouldBe 1
        }
    }

    context("withLock").config(coroutineTestScope = true) {
        test("runs the block under the lease and releases it") {
            val store = LockStore(testScheduler.timeSource).installed()

            val fence = store.locks().withLock(ORDERS) { lease -> lease.fence }

            fence shouldBe Outcome.Success(1L)
            store.holder(ORDERS) shouldBe null
            store.scripted.calls(LockScripts.release).size shouldBe 1
        }

        test("does not run the block for a busy lock or a failure") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ORDERS, 10.seconds)
            val runs = AtomicInt(0)

            store.locks().withLock(ORDERS) { runs += 1 } shouldBe Outcome.Failure(LockFailure.Busy)
            store.acquisitions = LOADING
            store.locks().withLock(ORDERS) { runs += 1 } shouldBe Outcome.Failure(LockFailure.Failed(LOADING_FAILURE))
            runs.load() shouldBe 0
        }

        test("renews the lease while the block runs") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks { leaseTime = 3.seconds }

            val done = locks.withLock(ORDERS) {
                delay(10.seconds)
                store.holder(ORDERS) != null
            }

            done shouldBe Outcome.Success(true)
            store.scripted.calls(LockScripts.renew).size shouldBe RENEWALS
        }

        test("cancels the block once another owner took the lock") {
            val start = testScheduler.currentTime
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks {
                leaseTime = 3.seconds
                events = recording.bus
                meters = recording.meters
            }

            val outcome = locks.withLock(ORDERS) {
                store.hold(ORDERS, 1.minutes)
                awaitCancellation()
            }

            outcome shouldBe Outcome.Failure(LockFailure.Lost)
            testScheduler.since(start) shouldBe 1_000.milliseconds
            store.holder(ORDERS) shouldBe LockStore.THIEF
            recording.events(count = 1) shouldBe listOf(PatternEvent.LeaseLost(LockStore.PREFIX))
            recording.counted("lock:lost") shouldBe 1
        }

        test("keeps the block running while failed renewals leave the lease alive") {
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks {
                leaseTime = 3.seconds
                events = recording.bus
            }

            val outcome = locks.withLock(ORDERS) {
                store.renewals = LOADING
                delay(1_500.milliseconds)
                store.renewals = null
                delay(3.seconds)
                ORDERS
            }

            outcome shouldBe Outcome.Success(ORDERS)
            recording.events(count = 1) shouldBe listOf(PatternEvent.RenewalFailed(LockStore.PREFIX, LOADING_FAILURE))
        }

        test("gives the lease up before it would run out unconfirmed") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks { leaseTime = 3.seconds }

            val outcome = locks.withLock(ORDERS) {
                store.renewals = LOADING
                awaitCancellation()
            }

            outcome shouldBe Outcome.Failure(LockFailure.Lost)
            testScheduler.since(start) shouldBe 2_000.milliseconds
        }

        test("cancels the block within the lease time of the acquire while every renewal hangs") {
            val start = testScheduler.currentTime
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            store.scripted.pause(LockScripts.acquire, 500.milliseconds)
            store.scripted.pause(LockScripts.renew, Duration.INFINITE)
            val locks = store.locks {
                leaseTime = 3.seconds
                renewal = 1.seconds
                events = recording.bus
            }

            val outcome = locks.withLock(ORDERS) { awaitCancellation() }

            outcome shouldBe Outcome.Failure(LockFailure.Lost)
            testScheduler.since(start) shouldBe locks.configuration.validity
            testScheduler.since(start) shouldBeLessThan 3.seconds
            recording.events(count = 1) shouldBe listOf(PatternEvent.LeaseLost(LockStore.PREFIX))
        }

        test("gives the lease up at once when the client was closed") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks { leaseTime = 30.seconds }

            val outcome = locks.withLock(ORDERS) {
                store.scripted.outage = ClientFailure.Closed
                awaitCancellation()
            }

            outcome shouldBe Outcome.Failure(LockFailure.Lost)
            testScheduler.since(start) shouldBe 10_000.milliseconds
        }

        test("releases the lease and throws on what the block throws") {
            val store = LockStore(testScheduler.timeSource).installed()

            shouldThrow<IllegalStateException> {
                store.locks().withLock(ORDERS) { error("broken") }
            }
            store.holder(ORDERS) shouldBe null
        }

        test("throws on the cancellation of a block that cancelled itself") {
            val store = LockStore(testScheduler.timeSource).installed()

            shouldThrow<CancellationException> {
                store.locks().withLock(ORDERS) { throw CancellationException("stopped") }
            }
            store.holder(ORDERS) shouldBe null
        }
    }

    context("a lease").config(coroutineTestScope = true) {
        test("is renewed and released only by its owner") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks()
            val acquired = locks.acquire(ORDERS)
            val lease = acquired.shouldBeInstanceOf<Outcome.Success<Lease>>().value

            lease.renew() shouldBe Outcome.Success(true)
            store.hold(ORDERS, 10.seconds)
            lease.renew() shouldBe Outcome.Success(false)
            lease.release() shouldBe Outcome.Success(false)
            store.holder(ORDERS) shouldBe LockStore.THIEF
        }

        test("shows neither its name, its fence nor its token") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks()
            val acquired = locks.acquire(ORDERS)
            val lease = acquired.shouldBeInstanceOf<Outcome.Success<Lease>>().value

            lease.toString() shouldBe "Lease(leaseTime=30s)"
            store.locks().toString() shouldBe "Locks(kredis:lock:)"
            store.scripted
                .calls(LockScripts.acquire)
                .first()
                .arguments shouldContain lease.token
        }
    }
})
