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

import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.TWO
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.VALUE_Y
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.Y
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.decimal
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.core.command.Safety
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SECOND: String = "1000"
private const val GETEX: String = "GETEX"
private const val SET: String = "SET"
private const val HALF: Double = 0.5
private val INSTANT: Instant = Instant.fromEpochMilliseconds(2)

class StringsTest : FunSpec({
    context("reading") {
        test("gets, deletes and expires single values") {
            recorded(Strings.get(KEY_A), bulk(X)) shouldBe Recorded(listOf("GET", A), success(VALUE_X))
            recorded(Strings.get(KEY_A), NIL) shouldBe Recorded(listOf("GET", A), success(null))
            recorded(Strings.getDelete(KEY_A), bulk(X)).words shouldBe listOf("GETDEL", A)
            recorded(Strings.getAndExpire(KEY_A, Expiry.In(1.seconds))).words shouldBe listOf(GETEX, A, "PX", SECOND)
            recorded(Strings.getAndExpire(KEY_A, Expiry.At(INSTANT))).words shouldBe listOf(GETEX, A, "PXAT", TWO)
            recorded(Strings.getAndPersist(KEY_A), NIL).words shouldBe listOf(GETEX, A, "PERSIST")
        }

        test("gets many values, lengths and ranges") {
            recorded(Strings.getMany(listOf(KEY_A, KEY_B)), elements(bulk(X), NIL)) shouldBe
                Recorded(listOf("MGET", A, B), success(listOf(VALUE_X, null)))
            recorded(Strings.length(KEY_A), integer(1)).result shouldBe success(1L)
            recorded(
                Strings.getRange(key = KEY_A, start = 0, end = 1),
                bulk(X),
            ).words shouldBe listOf("GETRANGE", A, ZERO, ONE)
        }

        test("declares an absolute expiry as idempotent and a relative one as unsafe") {
            Strings.getAndExpire(KEY_A, Expiry.At(INSTANT)).safety shouldBe Safety.Idempotent
            Strings.getAndExpire(KEY_A, Expiry.In(1.seconds)).safety shouldBe Safety.Unsafe
            Strings.get(KEY_A).safety shouldBe Safety.ReadOnly
        }
    }

    context("writing") {
        test("sets a value under every condition and lifetime") {
            recorded(Strings.set(KEY_A, VALUE_X)) shouldBe Recorded(listOf(SET, A, X), success(true))
            recorded(Strings.set(KEY_A, VALUE_X, condition = Condition.IfAbsent), NIL) shouldBe
                Recorded(listOf(SET, A, X, "NX"), success(false))
            recorded(
                Strings.set(
                    key = KEY_A,
                    value = VALUE_X,
                    lifetime = Expiry.In(1.seconds),
                    condition = Condition.IfPresent,
                ),
            ).words shouldBe listOf(SET, A, X, "PX", SECOND, "XX")
            recorded(Strings.set(KEY_A, VALUE_X, Lifetime.Kept)).words shouldBe listOf(SET, A, X, "KEEPTTL")
            recorded(Strings.set(KEY_A, VALUE_X, Expiry.At(INSTANT))).words shouldBe listOf(SET, A, X, "PXAT", TWO)
            recorded(Strings.setAndGet(KEY_A, VALUE_Y), bulk(X)) shouldBe
                Recorded(listOf(SET, A, Y, "GET"), success(VALUE_X))
        }

        test("declares repeatable writes as idempotent") {
            Strings.set(KEY_A, VALUE_X).safety shouldBe Safety.Idempotent
            Strings.set(KEY_A, VALUE_X, Expiry.At(INSTANT)).safety shouldBe Safety.Idempotent
            Strings.set(KEY_A, VALUE_X, Lifetime.Kept).safety shouldBe Safety.Idempotent
            Strings.set(KEY_A, VALUE_X, Expiry.In(1.seconds)).safety shouldBe Safety.Unsafe
            Strings.set(KEY_A, VALUE_X, condition = Condition.IfAbsent).safety shouldBe Safety.Unsafe
        }

        test("sets many values, counts and appends") {
            val entries = mapOf(KEY_A to VALUE_X, KEY_B to VALUE_Y)

            recorded(Strings.setMany(entries)).words shouldBe listOf("MSET", A, X, B, Y)
            recorded(Strings.setManyIfAbsent(entries), integer(1)).result shouldBe success(true)
            recorded(Strings.increment(KEY_A), integer(1)) shouldBe Recorded(listOf("INCRBY", A, ONE), success(1L))
            recorded(Strings.incrementDecimal(KEY_A, HALF), decimal(HALF)).result shouldBe success(HALF)
            recorded(Strings.append(KEY_A, VALUE_X), integer(1)).words shouldBe listOf("APPEND", A, X)
            recorded(Strings.setRange(KEY_A, 1, VALUE_X), integer(2)).words shouldBe listOf("SETRANGE", A, ONE, X)
        }

        test("refuses NaN, which Redis cannot read") {
            shouldThrow<IllegalArgumentException> { Strings.incrementDecimal(KEY_A, Double.NaN) }
        }
    }

    context("keys") {
        test("travel as keys and values as plain arguments") {
            Strings.setMany(mapOf(KEY_A to VALUE_X)).keys shouldBe listOf(KEY_A)
        }
    }
})
