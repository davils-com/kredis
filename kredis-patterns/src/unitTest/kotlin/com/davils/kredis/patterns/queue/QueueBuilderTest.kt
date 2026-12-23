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

package com.davils.kredis.patterns.queue

import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.Logger
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.ViolationCodes
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val NAME: String = "jobs"
private const val CONSUMER: String = "worker-1"

private fun codesOf(configure: QueueBuilder.() -> Unit): List<String> {
    val builder = QueueBuilder()
    builder.name = NAME
    builder.consumer = CONSUMER
    builder.configure()
    return builder.validate().violations.map { violation -> violation.code.value }
}

class QueueBuilderTest : FunSpec({
    context("defaults") {
        test("need nothing but a name and a consumer") {
            val builder = QueueBuilder()
            builder.name = NAME
            builder.consumer = CONSUMER
            val configuration = builder.build()

            configuration.group shouldBe QueueBuilder.DEFAULT_GROUP
            configuration.prefix shouldBe QueueBuilder.DEFAULT_PREFIX
            configuration.batchSize shouldBe QueueBuilder.DEFAULT_BATCH_SIZE
            configuration.blockTimeout shouldBe 5.seconds
            configuration.visibilityTimeout shouldBe 30.seconds
            configuration.maxDeliveries shouldBe QueueBuilder.DEFAULT_MAX_DELIVERIES
            configuration.maxLength shouldBe null
            configuration.backoff shouldBe QueueBuilder.DEFAULT_BACKOFF
            configuration.timeSource shouldBe TimeSource.Monotonic
            configuration.meters shouldBe null
            configuration.events shouldBe null
            configuration.toString() shouldBe "QueueConfiguration(name=jobs, group=workers, consumer=worker-1, " +
                "batchSize=16, visibilityTimeout=30s, maxDeliveries=5)"
        }
    }

    context("validation") {
        test("reports every problem at once") {
            val codes = codesOf {
                name = ""
                consumer = "a b"
                group = " "
                prefix = ""
                batchSize = 0
                blockTimeout = Duration.ZERO
                visibilityTimeout = Duration.ZERO
                maxDeliveries = 0
                maxLength = 0
                backoff = fixed(Duration.ZERO)
            }

            codes shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_PREFIX.value,
                ViolationCodes.INVALID_NAME.value,
                ViolationCodes.INVALID_NAME.value,
                ViolationCodes.INVALID_NAME.value,
                ViolationCodes.INVALID_BATCH_SIZE.value,
                ViolationCodes.INVALID_MAX_DELIVERIES.value,
                ViolationCodes.INVALID_BLOCK_TIMEOUT.value,
                ViolationCodes.INVALID_VISIBILITY_TIMEOUT.value,
                ViolationCodes.INVALID_VISIBILITY_TIMEOUT.value,
                ViolationCodes.INVALID_BACKOFF.value,
                ViolationCodes.INVALID_MAX_LENGTH.value,
            )
        }

        test("checks every limit at the limit and one past it") {
            codesOf {
                name = "a".repeat(Limits.MAX_NAME_LENGTH)
                batchSize = Limits.MAX_BATCH_SIZE
                maxDeliveries = Limits.MAX_DELIVERIES
                visibilityTimeout = Limits.MAX_DURATION
                maxLength = 1
            } shouldBe emptyList()
            codesOf {
                name = "a".repeat(Limits.MAX_NAME_LENGTH + 1)
                batchSize = Limits.MAX_BATCH_SIZE + 1
                maxDeliveries = Limits.MAX_DELIVERIES + 1
                visibilityTimeout = Limits.MAX_DURATION + 1.milliseconds
            } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_NAME.value,
                ViolationCodes.INVALID_BATCH_SIZE.value,
                ViolationCodes.INVALID_MAX_DELIVERIES.value,
                ViolationCodes.INVALID_VISIBILITY_TIMEOUT.value,
            )
        }

        test("refuses braces in the name of a queue and unpaired surrogates in every name and the prefix") {
            codesOf { name = "}jobs" } shouldBe listOf(ViolationCodes.INVALID_NAME.value)
            codesOf { name = "jo{bs}" } shouldBe listOf(ViolationCodes.INVALID_NAME.value)
            codesOf { name = "jobs\uD800" } shouldBe listOf(ViolationCodes.INVALID_NAME.value)
            codesOf { consumer = "worker\uDC00" } shouldBe listOf(ViolationCodes.INVALID_NAME.value)
            codesOf { group = "\uD800" } shouldBe listOf(ViolationCodes.INVALID_NAME.value)
            codesOf { prefix = "app\uD800:" } shouldBe listOf(ViolationCodes.INVALID_PREFIX.value)
            codesOf { consumer = "{worker}" } shouldBe emptyList()
        }

        test("refuses a visibility timeout that is not longer than the block timeout") {
            codesOf {
                blockTimeout = 10.seconds
                visibilityTimeout = 10.seconds
            } shouldBe listOf(ViolationCodes.INVALID_VISIBILITY_TIMEOUT.value)
        }

        test("closes the builder once it built") {
            val builder = QueueBuilder()
            builder.name = NAME
            builder.consumer = CONSUMER
            builder.build()

            listOf<() -> Unit>(
                { builder.name = "late" },
                { builder.consumer = "late" },
                { builder.group = "late" },
                { builder.prefix = "late:" },
                { builder.batchSize = 1 },
                { builder.blockTimeout = 1.seconds },
                { builder.visibilityTimeout = 2.seconds },
                { builder.maxDeliveries = 1 },
                { builder.maxLength = 1 },
                { builder.backoff = fixed(1.seconds) },
                { builder.timeSource = TimeSource.Monotonic },
                { builder.meters = null },
                { builder.events = null },
                { builder.logger = Logger.None },
                { builder.failures = null },
            ).forEach { change -> shouldThrow<IllegalStateException> { change() } }
        }

        test("throws from the factory without a name") {
            shouldThrow<ValidationException> { QueueBuilder().build() }
        }
    }
})
