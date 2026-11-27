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

package com.davils.kredis.commands

import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val INSTANT: Instant = Instant.fromEpochMilliseconds(2)
private val LATER: Instant = Instant.fromEpochMilliseconds(3)

class OptionsTest : FunSpec({
    context("an expiry") {
        test("compares its duration or its instant") {
            Expiry.In(1.seconds) shouldEqualOnly Expiry.In(1.seconds)
            Expiry.In(1.seconds) shouldDifferFrom listOf(Expiry.In(2.seconds), Expiry.At(INSTANT))
            Expiry.At(INSTANT) shouldEqualOnly Expiry.At(INSTANT)
            Expiry.At(INSTANT) shouldDifferFrom listOf(Expiry.At(LATER), Lifetime.Kept)
            Expiry.In(1.seconds).toString() shouldBe "In(1s)"
            Lifetime.Kept.toString() shouldBe "Kept"
        }
    }
})
