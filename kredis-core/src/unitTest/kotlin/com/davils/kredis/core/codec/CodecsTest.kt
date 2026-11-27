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

package com.davils.kredis.core.codec

import com.davils.kredis.core.reply.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.filter
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.bytestring.encodeToByteString

private const val HALVES: Double = 1.5

class CodecsTest : FunSpec({
    context("the codecs") {
        test("read back what they wrote") {
            checkAll(
                Arb.string(),
            ) { text -> Codecs.utf8.decode(Codecs.utf8.encode(text)) shouldBe DecodeResult.Decoded(text) }
            checkAll(
                Arb.long(),
            ) { number -> Codecs.long.decode(Codecs.long.encode(number)) shouldBe DecodeResult.Decoded(number) }
            checkAll(Arb.double().filter { number -> !number.isNaN() }) { number ->
                Codecs.double.decode(Codecs.double.encode(number)) shouldBe DecodeResult.Decoded(number)
            }
            Codecs.boolean.decode(Codecs.boolean.encode(true)) shouldBe DecodeResult.Decoded(true)
            Codecs.boolean.decode(Codecs.boolean.encode(false)) shouldBe DecodeResult.Decoded(false)
            val bytes = "x".encodeToByteString()
            Codecs.bytes.decode(Codecs.bytes.encode(bytes)) shouldBe DecodeResult.Decoded(bytes)
        }

        test("reject bytes that hold no value without repeating them") {
            val garbage = "never-shown".encodeToByteString()
            listOf(
                Codecs.long.decode(garbage),
                Codecs.double.decode(garbage),
                Codecs.boolean.decode(garbage),
            ).forEach { result ->
                result.shouldBeInstanceOf<DecodeResult.Rejected>().reason shouldNotContain "never-shown"
            }
        }
    }

    context("numbers") {
        test("are written as Redis reads them") {
            Numbers.text(Double.POSITIVE_INFINITY) shouldBe "+inf"
            Numbers.text(Double.NEGATIVE_INFINITY) shouldBe "-inf"
            Numbers.text(HALVES) shouldBe "1.5"
            shouldThrow<IllegalArgumentException> { Numbers.text(Double.NaN) }
        }

        test("are read as Redis writes them") {
            Numbers.parse("inf") shouldBe Double.POSITIVE_INFINITY
            Numbers.parse("-INF") shouldBe Double.NEGATIVE_INFINITY
            Numbers.parse("nan") shouldBe null
            Numbers.parse("NaN") shouldBe null
            Numbers.parse("x") shouldBe null
        }
    }
})
