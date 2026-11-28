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

package com.davils.kredis.serialization

import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.serialization.fixture.Point
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.json.Json

private const val DEPTH: Int = 3
private const val POINT_BYTES: Int = 13
private const val QUOTE: Char = '"'
private const val HIDDEN: String = "never-shown"

@OptIn(ExperimentalSerializationApi::class)
class SerializedTest : FunSpec({
    context("the codecs") {
        test("read back what they wrote in every format") {
            val codecs = listOf(
                Serialized.json<Point>(),
                Serialized.cbor(Point.serializer()),
                Serialized.protobuf(Point.serializer()),
                Serialized.binary(Point.serializer(), Cbor),
                Serialized.json(Point.serializer()),
            )
            checkAll(Arb.int(), Arb.int()) { x, y ->
                codecs.forEach { codec ->
                    codec.decode(
                        codec.encode(Point(x = x, y = y)),
                    ) shouldBe DecodeResult.Decoded(Point(x = x, y = y))
                }
            }
        }

        test("reject bytes they cannot read without naming them") {
            val garbage = "{$HIDDEN".encodeToByteString()
            listOf(
                Serialized.json<Point>(),
                Serialized.cbor(Point.serializer()),
                Serialized.protobuf(Point.serializer()),
            ).forEach { codec ->
                codec.decode(garbage).shouldBeInstanceOf<DecodeResult.Rejected>().reason shouldNotContain HIDDEN
            }
        }

        test("refuse bytes past their size limit before decoding them") {
            val limits = decodeLimits { maxBytes = POINT_BYTES }
            val json = Serialized.json<Point>(limits = limits)
            json.decode("""{"x":1,"y":2}""".encodeToByteString()) shouldBe DecodeResult.Decoded(Point(x = 1, y = 2))
            json.decode("""{"x":10,"y":2}""".encodeToByteString()).shouldBeInstanceOf<DecodeResult.Rejected>()
            val cbor = Serialized.cbor(Point.serializer(), limits)
            cbor.decode(ByteString(ByteArray(POINT_BYTES + 1))).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("refuse JSON nested past its limit before decoding it") {
            val codec = Serialized.json(
                ListSerializer(ListSerializer(ListSerializer(Int.serializer()))),
                limits = decodeLimits { maxDepth = DEPTH },
            )
            codec.decode("[[[1]]]".encodeToByteString()) shouldBe DecodeResult.Decoded(listOf(listOf(listOf(1))))
            codec.decode("[[[[1]]]]".encodeToByteString()).shouldBeInstanceOf<DecodeResult.Rejected>()
            val text = Serialized.json(String.serializer(), limits = decodeLimits { maxDepth = 1 })
            text.decode(""""[[[\"]]]"""".encodeToByteString()) shouldBe DecodeResult.Decoded("[[[" + QUOTE + "]]]")
        }

        test("survive hostile text") {
            val codec = Serialized.json<Point>(Json { ignoreUnknownKeys = true })
            checkAll(Arb.string()) { text -> codec.decode(text.encodeToByteString()) }
        }
    }

    context("the limits") {
        test("are checked at their bounds") {
            decodeLimits { maxBytes = Limits.MAX_BYTES }.maxBytes shouldBe Limits.MAX_BYTES
            decodeLimits { maxDepth = Limits.MAX_DEPTH }.maxDepth shouldBe Limits.MAX_DEPTH
            shouldThrow<ValidationException> { decodeLimits { maxBytes = 0 } }
            shouldThrow<ValidationException> { decodeLimits { maxBytes = Limits.MAX_BYTES + 1 } }
            shouldThrow<ValidationException> { decodeLimits { maxDepth = 0 } }
            shouldThrow<ValidationException> { decodeLimits { maxDepth = Limits.MAX_DEPTH + 1 } }
            DecodeLimits.DEFAULT.toString() shouldBe "DecodeLimits(maxBytes=16777216, maxDepth=64)"
        }
    }
})
