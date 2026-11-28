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

package com.davils.kredis.serialization.internal

import com.davils.kredis.serialization.Limits
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll

private const val DEPTH: Int = 4
private const val DEEPEST: Int = 12
private const val NOISE: Int = 64
private const val HEX: Int = 16
private const val MEBIBYTE: Int = 1_048_576

private val wrappers: List<(ByteArray) -> ByteArray> = listOf(
    { inner -> bytes("81") + inner },
    { inner -> bytes("9F") + inner + bytes("FF") },
    { inner -> bytes("A1 01") + inner },
    { inner -> bytes("BF 61 6B") + inner + bytes("FF") },
    { inner -> bytes("C1 81") + inner },
    { inner -> bytes("82 7F 61 61 FF") + inner },
)

private fun bytes(hex: String): ByteArray {
    val pairs = hex.split(' ').filter(String::isNotEmpty)
    return ByteArray(pairs.size) { index -> pairs[index].toInt(radix = HEX).toByte() }
}

private fun scanned(hex: String, maxDepth: Int = DEPTH): Nesting = CborNesting(bytes(hex), maxDepth).scan()

class CborNestingTest : FunSpec({
    context("the nesting of CBOR") {
        test("is counted to the limit and refused one past it") {
            scanned("81 81 81 80") shouldBe Nesting.WITHIN
            scanned("81 81 81 81 80") shouldBe Nesting.TOO_DEEP
            scanned("9F 9F 9F 9F FF FF FF FF") shouldBe Nesting.WITHIN
            scanned("9F 9F 9F 9F 9F FF FF FF FF FF") shouldBe Nesting.TOO_DEEP
            scanned("A1 01 A1 01 A1 01 A0") shouldBe Nesting.WITHIN
            scanned("A1 01 A1 01 A1 01 A1 01 A0") shouldBe Nesting.TOO_DEEP
        }

        test("refuses a megabyte of nested arrays without recursion") {
            val deep = bytes("81 ".repeat(MEBIBYTE) + "80")
            CborNesting(deep, maxDepth = Limits.MAX_DEPTH).scan() shouldBe Nesting.TOO_DEEP
        }

        test("reads every kind of item") {
            scanned("01 18 20 19 01 00 3A 00 00 00 01") shouldBe Nesting.WITHIN
            scanned("1B 00 00 00 00 00 00 00 01") shouldBe Nesting.WITHIN
            scanned("43 01 02 03 62 61 62") shouldBe Nesting.WITHIN
            scanned("5F 41 01 40 FF 7F 61 61 FF") shouldBe Nesting.WITHIN
            scanned("C1 C2 01 F4 F5 F6 F8 20") shouldBe Nesting.WITHIN
            scanned("F9 00 00 FA 00 00 00 00 FB 00 00 00 00 00 00 00 00") shouldBe Nesting.WITHIN
            scanned("82 01 9F FF A2 01 02 03 80") shouldBe Nesting.WITHIN
            scanned("") shouldBe Nesting.WITHIN
        }

        test("refuses bytes that are no CBOR") {
            listOf(
                bytes("81"),
                bytes("A1 01"),
                bytes("FF"),
                bytes("81 FF"),
                bytes("9F C1 FF"),
                bytes("C1"),
                bytes("1C"),
                bytes("1F"),
                bytes("DF"),
                bytes("19 01"),
                bytes("42 01"),
                bytes("5A FF FF FF FF"),
                bytes("5B FF FF FF FF FF FF FF FF"),
                bytes("9B FF FF FF FF FF FF FF FF"),
                bytes("9A 00 01 00 00 01"),
                bytes("5F 61 61 FF"),
                bytes("5F 5F FF FF"),
                bytes("7F 61"),
                bytes("7F 61 61"),
            ).forEach { input -> CborNesting(input, DEPTH).scan() shouldBe Nesting.MALFORMED }
        }

        test("counts every container however it is written") {
            checkAll(
                genA = Arb.list(Arb.element(wrappers), range = 1..DEEPEST),
                genB = Arb.int(1..DEEPEST),
            ) { levels, maxDepth ->
                val input = levels.fold(bytes("01")) { inner, wrap -> wrap(inner) }
                val expected = Nesting.WITHIN.takeIf { levels.size <= maxDepth } ?: Nesting.TOO_DEEP
                CborNesting(input, maxDepth).scan() shouldBe expected
            }
        }

        test("never throws on hostile bytes") {
            checkAll(
                genA = Arb.byteArray(length = Arb.int(0..NOISE), content = Arb.byte()),
                genB = Arb.int(1..DEEPEST),
            ) { input, maxDepth ->
                CborNesting(input, maxDepth).scan()
            }
        }
    }
})
