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
import com.davils.kredis.serialization.fixture.Chain
import com.davils.kredis.serialization.fixture.Line
import com.davils.kredis.serialization.fixture.NestedLists
import com.davils.kredis.serialization.fixture.PlainFormat
import com.davils.kredis.serialization.fixture.Point
import com.davils.kredis.serialization.fixture.Shape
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
import kotlinx.serialization.json.JsonElement

private const val DEPTH: Int = 3
private const val POINT_BYTES: Int = 13
private const val QUOTE: Char = '"'
private const val HIDDEN: String = "never-shown"
private const val ARRAY: String = "81 "
private const val EMPTY: String = "80"
private const val BREAK: String = "FF"
private const val HEX: Int = 16
private const val LINE_BREAK: Char = '\n'
private const val MEBIBYTE: Int = 1_048_576

private fun cbor(hex: String): ByteString {
    val pairs = hex.split(' ')
    return ByteString(ByteArray(pairs.size) { index -> pairs[index].toInt(radix = HEX).toByte() })
}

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

        test("refuse JSON nested past its limit even when comments hide the quotes") {
            val format = Json { allowComments = true }
            val limits = decodeLimits { maxDepth = DEPTH }
            val codec = Serialized.json(JsonElement.serializer(), format, limits)
            val hidden = "/*\"*/" + "[".repeat(DEPTH + 1) + "]".repeat(DEPTH + 1) + "/*\"*/"
            codec.decode(hidden.encodeToByteString()).shouldBeInstanceOf<DecodeResult.Rejected>()
            val within = """/*"*/[ /* ]]]" */ [[1]] // [[[[""" + LINE_BREAK + "]"
            codec.decode(within.encodeToByteString()).shouldBeInstanceOf<DecodeResult.Decoded<*>>()
            val unclosed = "[[[1]]] /* [[[["
            codec.decode(unclosed.encodeToByteString()).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("refuse JSON nested past its limit through the limit of kotlinx-serialization itself") {
            val format = Json {
                allowComments = true
                isLenient = true
            }
            val codec = Serialized.json(JsonElement.serializer(), format, decodeLimits { maxDepth = DEPTH })
            val literal = "[a/*," + "[".repeat(DEPTH) + "]".repeat(DEPTH) + "]"
            codec.decode(literal.encodeToByteString()).shouldBeInstanceOf<DecodeResult.Rejected>()
            val chains = Serialized.json(Chain.serializer(), format, decodeLimits { maxDepth = DEPTH })
            val deep = "{\"child\":".repeat(DEPTH) + "{}" + "}".repeat(DEPTH)
            chains.decode(deep.encodeToByteString()).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("refuse CBOR nested past its limit before decoding it") {
            val limits = decodeLimits { maxDepth = DEPTH }
            val chains = Serialized.cbor(Chain.serializer(), limits)
            chains.decode(chains.encode(Chain.of(DEPTH))) shouldBe DecodeResult.Decoded(Chain.of(DEPTH))
            chains.decode(chains.encode(Chain.of(DEPTH + 1))).shouldBeInstanceOf<DecodeResult.Rejected>()
            val lists = Serialized.binary(NestedLists, Cbor, limits)
            lists.decode(cbor(ARRAY.repeat(DEPTH - 1) + EMPTY)).shouldBeInstanceOf<DecodeResult.Decoded<*>>()
            lists.decode(cbor(ARRAY.repeat(DEPTH) + EMPTY)).shouldBeInstanceOf<DecodeResult.Rejected>()
            lists.decode(cbor(BREAK)).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("reject a megabyte of nested CBOR arrays instead of overflowing the stack") {
            val codec = Serialized.cbor(NestedLists)
            codec.decode(cbor(ARRAY.repeat(MEBIBYTE) + EMPTY)).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("refuse a ProtoBuf type that is recursive or nests past the limit") {
            shouldThrow<IllegalArgumentException> { Serialized.protobuf(Chain.serializer()) }
            shouldThrow<IllegalArgumentException> { Serialized.protobuf(Shape.serializer()) }
            val line = Line(points = listOf(Point(x = 1, y = 2)))
            val codec = Serialized.protobuf(Line.serializer(), decodeLimits { maxDepth = DEPTH })
            codec.decode(codec.encode(line)) shouldBe DecodeResult.Decoded(line)
            shouldThrow<IllegalArgumentException> {
                Serialized.protobuf(Line.serializer(), decodeLimits { maxDepth = DEPTH - 1 })
            }
        }

        test("refuse a binary format whose nesting it cannot check") {
            shouldThrow<IllegalArgumentException> { Serialized.binary(Point.serializer(), PlainFormat) }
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
