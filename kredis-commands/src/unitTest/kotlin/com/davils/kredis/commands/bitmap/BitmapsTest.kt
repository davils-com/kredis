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

package com.davils.kredis.commands.bitmap

import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.TWO
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.core.command.Safety
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val BITS: Int = 8
private const val OTHER_BITS: Int = 16
private const val BITOP: String = "BITOP"
private val UNSIGNED: BitFieldType = BitFieldType(BITS)
private val SIGNED: BitFieldType = BitFieldType(BITS, isSigned = true)

private val operations: Map<BitOperation, String> = mapOf(
    BitOperation.And to "AND",
    BitOperation.Or to "OR",
    BitOperation.Xor to "XOR",
    BitOperation.Not to "NOT",
)

private val overflows: Map<BitFieldOverflow, String> = mapOf(
    BitFieldOverflow.Wrap to "WRAP",
    BitFieldOverflow.Saturate to "SAT",
    BitFieldOverflow.Fail to "FAIL",
)

class BitmapsTest : FunSpec({
    context("bits") {
        test("sets, gets, counts and finds bits") {
            recorded(Bitmaps.set(KEY_A, 1, isSet = true), integer(0)) shouldBe
                Recorded(listOf("SETBIT", A, ONE, ONE), success(false))
            recorded(Bitmaps.set(KEY_A, 1, isSet = false), integer(1)).words shouldBe listOf("SETBIT", A, ONE, ZERO)
            recorded(Bitmaps.get(KEY_A, 1), integer(1)).result shouldBe success(true)
            recorded(Bitmaps.count(KEY_A), integer(2)).words shouldBe listOf("BITCOUNT", A)
            recorded(Bitmaps.count(KEY_A, BitRange(start = 0, end = 1, isInBits = true)), integer(1)).words shouldBe
                listOf("BITCOUNT", A, ZERO, ONE, "BIT")
            recorded(Bitmaps.position(KEY_A, isSet = true, BitRange(start = 0, end = 2)), integer(1)).words shouldBe
                listOf("BITPOS", A, ONE, ZERO, TWO, "BYTE")
            recorded(Bitmaps.position(KEY_A, isSet = false), integer(0)).words shouldBe listOf("BITPOS", A, ZERO)
        }

        test("combines bitmaps with every operation") {
            operations.forEach { (operation, token) ->
                recorded(Bitmaps.operate(operation, KEY_A, listOf(KEY_B)), integer(1)).words shouldBe
                    listOf(BITOP, token, A, B)
            }
        }
    }

    context("the retry safety of an operation") {
        test("refuses to retry a negation or exclusive or in place") {
            Bitmaps.operate(BitOperation.Not, KEY_A, listOf(KEY_A)).safety shouldBe Safety.Unsafe
            Bitmaps.operate(BitOperation.Xor, KEY_A, listOf(KEY_B, KEY_A)).safety shouldBe Safety.Unsafe
            Bitmaps.operate(BitOperation.Not, KEY_A, listOf(KEY_B)).safety shouldBe Safety.Idempotent
            Bitmaps.operate(BitOperation.Xor, KEY_A, listOf(KEY_B, KEY_B)).safety shouldBe Safety.Idempotent
            Bitmaps.operate(BitOperation.And, KEY_A, listOf(KEY_A, KEY_B)).safety shouldBe Safety.Idempotent
            Bitmaps.operate(BitOperation.Or, KEY_A, listOf(KEY_A, KEY_B)).safety shouldBe Safety.Idempotent
        }
    }

    context("bit fields") {
        test("gets, sets and increments fields under an overflow policy") {
            val fields = listOf(
                BitFieldOperation.Overflow(BitFieldOverflow.Saturate),
                BitFieldOperation.Get(UNSIGNED, 0),
                BitFieldOperation.Set(type = SIGNED, offset = 0, value = 1),
                BitFieldOperation.Increment(type = UNSIGNED, offset = 0, by = 1),
            )

            recorded(Bitmaps.field(KEY_A, fields), elements(integer(0), integer(1), NIL)) shouldBe Recorded(
                listOf("BITFIELD", A, "OVERFLOW", "SAT") +
                    listOf("GET", "u8", ZERO, "SET", "i8", ZERO, ONE, "INCRBY", "u8", ZERO, ONE),
                success(listOf(0L, 1L, null)),
            )
        }

        test("names every overflow policy") {
            overflows.forEach { (overflow, token) ->
                val field = listOf(BitFieldOperation.Overflow(overflow))
                recorded(
                    Bitmaps.field(KEY_A, field),
                    elements(),
                ).words shouldBe listOf("BITFIELD", A, "OVERFLOW", token)
            }
        }
    }

    context("values") {
        test("compare every property") {
            UNSIGNED shouldEqualOnly BitFieldType(BITS)
            UNSIGNED shouldDifferFrom listOf(SIGNED, BitFieldType(OTHER_BITS))
            BitRange(start = 0, end = 1) shouldEqualOnly BitRange(start = 0, end = 1)
            BitRange(
                start = 0,
                end = 1,
            ) shouldDifferFrom listOf(
                BitRange(start = 1, end = 1),
                BitRange(start = 0, end = 2),
                BitRange(start = 0, end = 1, isInBits = true),
            )
            BitFieldOperation.Get(UNSIGNED, 0) shouldEqualOnly BitFieldOperation.Get(UNSIGNED, 0)
            BitFieldOperation.Get(UNSIGNED, 0) shouldDifferFrom listOf(
                BitFieldOperation.Get(SIGNED, 0),
                BitFieldOperation.Get(UNSIGNED, 1),
            )
            BitFieldOperation.Set(
                type = UNSIGNED,
                offset = 0,
                value = 1,
            ) shouldEqualOnly BitFieldOperation.Set(type = UNSIGNED, offset = 0, value = 1)
            BitFieldOperation.Set(type = UNSIGNED, offset = 0, value = 1) shouldDifferFrom listOf(
                BitFieldOperation.Set(type = SIGNED, offset = 0, value = 1),
                BitFieldOperation.Set(type = UNSIGNED, offset = 1, value = 1),
                BitFieldOperation.Set(type = UNSIGNED, offset = 0, value = 2),
            )
            BitFieldOperation.Increment(
                type = UNSIGNED,
                offset = 0,
                by = 1,
            ) shouldEqualOnly BitFieldOperation.Increment(type = UNSIGNED, offset = 0, by = 1)
            BitFieldOperation.Increment(type = UNSIGNED, offset = 0, by = 1) shouldDifferFrom listOf(
                BitFieldOperation.Increment(type = SIGNED, offset = 0, by = 1),
                BitFieldOperation.Increment(type = UNSIGNED, offset = 1, by = 1),
                BitFieldOperation.Increment(type = UNSIGNED, offset = 0, by = 2),
            )
            BitFieldOperation.Overflow(
                BitFieldOverflow.Wrap,
            ) shouldEqualOnly BitFieldOperation.Overflow(BitFieldOverflow.Wrap)
            BitFieldOperation.Overflow(BitFieldOverflow.Wrap) shouldDifferFrom listOf(
                BitFieldOperation.Overflow(BitFieldOverflow.Fail),
            )
            UNSIGNED.toString() shouldBe "u8"
        }
    }
})
