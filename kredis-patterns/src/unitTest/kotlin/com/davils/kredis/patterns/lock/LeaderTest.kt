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
import com.davils.kredis.patterns.fixture.Recording
import com.davils.kredis.patterns.fixture.since
import com.davils.kredis.patterns.internal.LockScripts
import com.davils.kredis.patterns.lock.fixture.LockStore
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ELECTION: String = "scheduler"
private const val RENEWALS: Int = 8

private fun Outcome<StateFlow<Leadership>, ClientFailure>.state(): StateFlow<Leadership> =
    shouldBeInstanceOf<Outcome.Success<StateFlow<Leadership>>>().value

private fun Outcome<StateFlow<Leadership>, ClientFailure>.codes(): List<String> {
    val failure = shouldBeInstanceOf<Outcome.Failure<ClientFailure>>().failure as ClientFailure.Invalid
    return failure.report.violations.map { violation -> violation.code.value }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LeaderTest : FunSpec({
    context("an election").config(coroutineTestScope = true) {
        test("leads with the fence of its lease and renews it while it leads") {
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks {
                leaseTime = 3.seconds
                meters = recording.meters
            }

            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.runCurrent()
            state.value shouldBe Leadership.Leading(1)
            recording.leaders() shouldBe 1.0
            testScheduler.advanceTimeBy(10.seconds)

            state.value shouldBe Leadership.Leading(1)
            store.scripted.calls(LockScripts.renew).size shouldBeGreaterThan RENEWALS
        }

        test("follows while another process leads and takes over once its lease ends") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ELECTION, 5.seconds)

            val locks = store.locks()
            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.runCurrent()
            state.value shouldBe Leadership.Following
            testScheduler.advanceTimeBy(6.seconds)

            state.value shouldBe Leadership.Leading(1)
        }

        test("keeps asking while the leader holds a lock without expiry") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.holdForever(ELECTION)

            val locks = store.locks()
            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.advanceTimeBy(10.seconds)
            state.value shouldBe Leadership.Following
            store.free(ELECTION)
            testScheduler.advanceTimeBy(1.minutes)

            state.value shouldBe Leadership.Leading(1)
        }

        test("wakes up when it hears the lock released") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.hold(ELECTION, 10.minutes)
            val locks = store.locks()
            val elected = locks.leader(ELECTION, backgroundScope) {
                retry = 1.minutes
                maxRetry = 1.minutes
            }
            val state = elected.state()
            testScheduler.advanceTimeBy(100.milliseconds)
            store.free(ELECTION)
            store.signals.release(LockStore.channelOf(ELECTION))
            testScheduler.runCurrent()

            state.value shouldBe Leadership.Leading(1)
        }

        test("loses its leadership to a thief and leads again with a higher fence") {
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks {
                leaseTime = 3.seconds
                events = recording.bus
            }
            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.runCurrent()
            store.hold(ELECTION, 1.minutes)
            testScheduler.advanceTimeBy(5.seconds)

            state.value shouldBe Leadership.Following
            store.free(ELECTION)
            testScheduler.advanceTimeBy(1.minutes)
            state.value shouldBe Leadership.Leading(2)
            recording.events(count = 4) shouldBe listOf(
                PatternEvent.LeadershipChanged(LockStore.PREFIX, isLeading = true),
                PatternEvent.LeaseLost(LockStore.PREFIX),
                PatternEvent.LeadershipChanged(LockStore.PREFIX, isLeading = false),
                PatternEvent.LeadershipChanged(LockStore.PREFIX, isLeading = true),
            )
        }

        test("stops leading within the lease time of the acquire while every renewal hangs") {
            val start = testScheduler.currentTime
            val store = LockStore(testScheduler.timeSource).installed()
            store.scripted.pause(LockScripts.acquire, 500.milliseconds)
            store.scripted.pause(LockScripts.renew, Duration.INFINITE)
            val locks = store.locks {
                leaseTime = 3.seconds
                renewal = 1.seconds
            }
            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.advanceTimeBy(600.milliseconds)
            state.value shouldBe Leadership.Leading(1)

            val lost = state.first { leadership -> leadership !is Leadership.Leading }

            lost shouldBe Leadership.Lost
            testScheduler.since(start) shouldBe locks.configuration.validity
        }

        test("is lost while Redis cannot be asked and leads once it can") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.acquisitions = LOADING

            val locks = store.locks()
            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.runCurrent()
            state.value shouldBe Leadership.Lost
            store.acquisitions = null
            testScheduler.advanceTimeBy(5.seconds)

            state.value shouldBe Leadership.Leading(1)
        }

        test("resigns and releases the lock when its scope ends") {
            val recording = Recording(backgroundScope)
            val store = LockStore(testScheduler.timeSource).installed()
            val scope = CoroutineScope(backgroundScope.coroutineContext + Job())
            val locks = store.locks { meters = recording.meters }
            val state = locks.leader(ELECTION, scope).state()
            testScheduler.runCurrent()

            scope.cancel()
            testScheduler.runCurrent()

            state.value shouldBe Leadership.Lost
            store.holder(ELECTION) shouldBe null
            recording.leaders() shouldBe 0.0
        }

        test("ends once the client was closed") {
            val store = LockStore(testScheduler.timeSource).installed()
            store.scripted.outage = ClientFailure.Closed

            val locks = store.locks()
            val state = locks.leader(ELECTION, backgroundScope).state()
            testScheduler.advanceTimeBy(1.minutes)

            state.value shouldBe Leadership.Lost
            store.scripted.calls shouldBe 1
        }

        test("refuses an invalid name and invalid options before it starts") {
            val store = LockStore(testScheduler.timeSource).installed()
            val locks = store.locks()

            locks.leader("", backgroundScope).codes() shouldBe listOf(ViolationCodes.INVALID_LOCK_NAME.value)
            val instant = locks.leader(ELECTION, backgroundScope) { retry = 0.seconds }
            val inverted = locks.leader(ELECTION, backgroundScope) {
                retry = 10.seconds
                maxRetry = 5.seconds
            }
            val endless = locks.leader(ELECTION, backgroundScope) { maxRetry = Limits.MAX_DURATION + 1.milliseconds }

            listOf(instant, inverted, endless).forEach { refused ->
                refused.codes() shouldBe listOf(ViolationCodes.INVALID_RETRY.value)
            }
            store.scripted.calls shouldBe 0
        }

        test("describes its options") {
            val builder = ElectionOptionsBuilder()
            builder.retry = 2.seconds
            builder.maxRetry = Limits.MAX_DURATION

            builder.build().toString() shouldBe "ElectionOptions(retry=2s, maxRetry=365d)"
        }
    }
})
