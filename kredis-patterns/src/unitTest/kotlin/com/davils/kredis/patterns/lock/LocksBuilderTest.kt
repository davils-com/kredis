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

import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.Logger
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.ViolationCodes
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private fun codesOf(configure: LocksBuilder.() -> Unit): List<String> {
    val builder = LocksBuilder()
    builder.configure()
    return builder.validate().violations.map { violation -> violation.code.value }
}

class LocksBuilderTest : FunSpec({
    context("defaults") {
        test("renew a lease three times within its lease time") {
            val locks = locks(FakeCommands())

            locks.configuration.renewal shouldBe 10.seconds
            locks.configuration.pubSub shouldBe null
            locks.configuration.meters shouldBe null
            locks.configuration.events shouldBe null
            locks.configuration.toString() shouldBe "LocksConfiguration(prefix=kredis:lock:, leaseTime=30s, " +
                "renewal=10s, retryInterval=1s, pubSub=false)"
        }

        test("keep a renewal that was set") {
            val locks = locks(FakeCommands()) {
                prefix = "app:"
                leaseTime = 6.seconds
                renewal = 1.seconds
                retryInterval = 100.milliseconds
            }

            locks.configuration.prefix shouldBe "app:"
            locks.configuration.renewal shouldBe 1.seconds
            locks.configuration.retryInterval shouldBe 100.milliseconds
        }
    }

    context("validation") {
        test("reports every problem at once") {
            val codes = codesOf {
                prefix = ""
                leaseTime = Duration.ZERO
                renewal = Duration.ZERO
                retryInterval = Duration.ZERO
            }

            codes shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_PREFIX.value,
                ViolationCodes.INVALID_LEASE_TIME.value,
                ViolationCodes.INVALID_RETRY_INTERVAL.value,
                ViolationCodes.INVALID_RENEWAL.value,
            )
        }

        test("refuses a renewal that is not shorter than the validity of the lease") {
            val validity = locks(FakeCommands()).configuration.validity

            validity shouldBe 29_698.milliseconds
            codesOf { renewal = LocksBuilder.DEFAULT_LEASE_TIME } shouldBe listOf(ViolationCodes.INVALID_RENEWAL.value)
            codesOf { renewal = validity } shouldBe listOf(ViolationCodes.INVALID_RENEWAL.value)
            codesOf { renewal = validity - 1.milliseconds } shouldBe emptyList()
        }

        test("refuses braces in the prefix and a prefix past its limit") {
            codesOf { prefix = "a{b" } shouldBe listOf(ViolationCodes.INVALID_PREFIX.value)
            codesOf { prefix = "a}b" } shouldBe listOf(ViolationCodes.INVALID_PREFIX.value)
            codesOf { prefix = "a".repeat(Limits.MAX_PREFIX_LENGTH) } shouldBe emptyList()
            codesOf { prefix = "a".repeat(Limits.MAX_PREFIX_LENGTH + 1) } shouldBe
                listOf(ViolationCodes.INVALID_PREFIX.value)
        }

        test("refuses a lease time past its limit") {
            codesOf { leaseTime = Limits.MAX_DURATION } shouldBe emptyList()
            codesOf { leaseTime = Limits.MAX_DURATION + 1.milliseconds } shouldBe
                listOf(ViolationCodes.INVALID_LEASE_TIME.value)
        }

        test("throws from the factory") {
            shouldThrow<ValidationException> { locks(FakeCommands()) { prefix = "" } }
        }

        test("closes the builder once it built") {
            val builder = LocksBuilder()
            builder.build()

            shouldThrow<IllegalStateException> { builder.prefix = "late:" }
            shouldThrow<IllegalStateException> { builder.leaseTime = 1.seconds }
            shouldThrow<IllegalStateException> { builder.renewal = 1.seconds }
            shouldThrow<IllegalStateException> { builder.retryInterval = 1.seconds }
            shouldThrow<IllegalStateException> { builder.pubSub = null }
            shouldThrow<IllegalStateException> { builder.timeSource = kotlin.time.TimeSource.Monotonic }
            shouldThrow<IllegalStateException> { builder.meters = null }
            shouldThrow<IllegalStateException> { builder.events = null }
            shouldThrow<IllegalStateException> { builder.logger = Logger.None }
        }

        test("closes the options of an election once they are built") {
            val builder = ElectionOptionsBuilder()
            builder.build()

            shouldThrow<IllegalStateException> { builder.retry = 1.seconds }
            shouldThrow<IllegalStateException> { builder.maxRetry = 1.seconds }
        }
    }
})
