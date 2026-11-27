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

package com.davils.kredis.commands.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val FOREVER: String = "0"
private const val NEGATIVE: Long = -5
private const val LONG: Long = 12_345

class TimeoutsTest : FunSpec({
    context("a timeout in seconds") {
        test("is written in decimal seconds with three fraction digits") {
            Timeouts.secondsOf(1.milliseconds) shouldBe "0.001"
            Timeouts.secondsOf(LONG.milliseconds) shouldBe "12.345"
            Timeouts.secondsOf(1.seconds) shouldBe "1.000"
        }

        test("waits without limit for infinity and for zero, as Redis reads zero") {
            Timeouts.secondsOf(Duration.INFINITE) shouldBe FOREVER
            Timeouts.secondsOf(Duration.ZERO) shouldBe FOREVER
            Timeouts.limitOf(Duration.INFINITE) shouldBe null
            Timeouts.limitOf(Duration.ZERO) shouldBe null
        }

        test("waits one millisecond below the resolution of Redis instead of forever") {
            Timeouts.secondsOf(1.microseconds) shouldBe "0.001"
            Timeouts.millisecondsOf(1.microseconds) shouldBe 1L
            Timeouts.limitOf(1.microseconds) shouldBe 1.milliseconds
        }

        test("keeps a negative timeout negative so that the server refuses it") {
            Timeouts.secondsOf(NEGATIVE.milliseconds) shouldBe NEGATIVE.toString()
            Timeouts.millisecondsOf(NEGATIVE.milliseconds) shouldBe NEGATIVE
            Timeouts.limitOf(NEGATIVE.milliseconds) shouldBe null
        }
    }
})
