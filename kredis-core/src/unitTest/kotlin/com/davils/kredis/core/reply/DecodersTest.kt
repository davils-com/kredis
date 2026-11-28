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

package com.davils.kredis.core.reply

import com.davils.kredis.core.Protocol
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.fixture.MARKER
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.elements
import com.davils.kredis.core.fixture.entries
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.fixture.replies
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private const val HIDDEN: String = "never-shown"
private const val THREE: Long = 3L
private const val FOUR: Long = 4L
private const val HALVES: Double = 1.5
private const val COLLIDING_BLOCKS: Int = 16
private val COLLIDING_BUDGET: Duration = 5.seconds
private val BLOCKS: List<ByteArray> = listOf("Aa".encodeToByteArray(), "BB".encodeToByteArray())

private fun sizeOf(result: DecodeResult<Map<*, *>>): Int {
    val decoded = result.shouldBeInstanceOf<DecodeResult.Decoded<Map<*, *>>>()
    return decoded.value.size
}

private fun collidingNames(blocks: Int): List<ByteString> {
    var names = listOf(ByteArray(0))
    repeat(blocks) { names = names.flatMap { name -> BLOCKS.map { block -> name + block } } }
    return names.map(::ByteString)
}

class DecodersTest : FunSpec({
    context("scalars") {
        test("decode the reply they expect") {
            Decoders.ok.decode(Reply.Status("OK")) shouldBe DecodeResult.Decoded(Unit)
            Decoders.unit.decode(Reply.Nil) shouldBe DecodeResult.Decoded(Unit)
            Decoders.status.decode(Reply.Status("x")) shouldBe DecodeResult.Decoded("x")
            Decoders.integer.decode(integer(THREE)) shouldBe DecodeResult.Decoded(THREE)
            Decoders.boolean.decode(Reply.Bool(true)) shouldBe DecodeResult.Decoded(true)
            Decoders.boolean.decode(integer(0)) shouldBe DecodeResult.Decoded(false)
            Decoders.bytes.decode(bulk("b")) shouldBe DecodeResult.Decoded("b".encodeToByteString())
            Decoders.text.decode(bulk("t")) shouldBe DecodeResult.Decoded("t")
            Decoders.text.decode(Reply.Status("s")) shouldBe DecodeResult.Decoded("s")
            Decoders.text.decode(Reply.Verbatim(format = "txt", text = "v")) shouldBe DecodeResult.Decoded("v")
            Decoders.decimal.decode(Reply.Decimal(HALVES)) shouldBe DecodeResult.Decoded(HALVES)
            Decoders.decimal.decode(integer(2)) shouldBe DecodeResult.Decoded(2.0)
            Decoders.decimal.decode(bulk("-inf")) shouldBe DecodeResult.Decoded(Double.NEGATIVE_INFINITY)
            Decoders.reply.decode(Reply.Nil) shouldBe DecodeResult.Decoded(Reply.Nil)
        }

        test("reject other replies without repeating their content") {
            listOf(
                Decoders.ok.decode(Reply.Status(HIDDEN)),
                Decoders.status.decode(bulk(HIDDEN)),
                Decoders.integer.decode(bulk(HIDDEN)),
                Decoders.boolean.decode(integer(2)),
                Decoders.boolean.decode(bulk(HIDDEN)),
                Decoders.bytes.decode(Reply.Status(HIDDEN)),
                Decoders.text.decode(integer(1)),
                Decoders.decimal.decode(bulk(HIDDEN)),
            ).forEach { result ->
                result.shouldBeInstanceOf<DecodeResult.Rejected>().reason shouldNotContain HIDDEN
            }
        }

        test("name the shape of the reply they reject but never its content") {
            val shapes = listOf(
                Reply.Status(HIDDEN) to "a status",
                Reply.Error(HIDDEN) to "an error",
                integer(1) to "an integer",
                bulk(HIDDEN) to "a bulk string of 11 bytes",
                Reply.Verbatim(format = "txt", text = HIDDEN) to "a verbatim string",
                Reply.Nil to "nil",
                Reply.Bool(true) to "a boolean",
                Reply.Decimal(HALVES) to "a double",
                Reply.BigNumber(HIDDEN) to "a big number",
                elements(bulk(HIDDEN)) to "an array of 1 elements",
                Reply.Members(listOf(bulk(HIDDEN), bulk(HIDDEN))) to "a set of 2 members",
                entries(bulk(HIDDEN) to bulk(HIDDEN)) to "a map of 1 entries",
                Reply.Push(emptyList()) to "a push of 0 elements",
            )
            shapes.forEach { (reply, shape) ->
                Decoders.rejected("nil", reply) shouldBe DecodeResult.Rejected("expected nil but got $shape")
            }
        }

        test("decode or reject any reply without throwing and without repeating its content") {
            val decoders = listOf(
                Decoders.ok,
                Decoders.status,
                Decoders.integer,
                Decoders.boolean,
                Decoders.bytes,
                Decoders.text,
                Decoders.decimal,
                Decoders.list(Decoders.text),
                Decoders.map(Decoders.text, Decoders.integer),
                Decoders.nullable(Decoders.list(Decoders.decimal)),
            )
            checkAll(replies()) { reply ->
                decoders.forEach { decoder ->
                    val result = decoder.decode(reply)
                    (result as? DecodeResult.Rejected)?.reason.orEmpty() shouldNotContain MARKER
                }
            }
        }

        test("reject an OK or a number in a reply of another type") {
            Decoders.ok.decode(integer(1)).shouldBeInstanceOf<DecodeResult.Rejected>()
            Decoders.decimal.decode(Reply.Nil).shouldBeInstanceOf<DecodeResult.Rejected>()
            Decoders.decimal.decode(Reply.Bool(true)).shouldBeInstanceOf<DecodeResult.Rejected>()
        }
    }

    context("combinators") {
        test("decode absence, lists and maps") {
            Decoders.nullable(Decoders.text).decode(Reply.Nil) shouldBe DecodeResult.Decoded(null)
            Decoders.nullable(Decoders.text).decode(bulk("a")) shouldBe DecodeResult.Decoded("a")
            Decoders.list(Decoders.integer).decode(elements(integer(1), integer(2))) shouldBe
                DecodeResult.Decoded(listOf(1L, 2L))
            Decoders.list(Decoders.integer).decode(Reply.Members(listOf(integer(1)))) shouldBe
                DecodeResult.Decoded(listOf(1L))
            Decoders.map(Decoders.text, Decoders.integer).decode(entries(bulk("a") to integer(1))) shouldBe
                DecodeResult.Decoded(mapOf("a" to 1L))
            Decoders.map(Decoders.text, Decoders.integer).decode(elements(bulk("a"), integer(1))) shouldBe
                DecodeResult.Decoded(mapOf("a" to 1L))
            Decoders
                .mapped(
                    Decoders.integer,
                ) { value -> value * 2 }
                .decode(integer(2)) shouldBe DecodeResult.Decoded(FOUR)
        }

        test("name the element, key or value that has the wrong shape") {
            val list = Decoders.list(Decoders.integer).decode(elements(integer(1), bulk("x")))
            list.shouldBeInstanceOf<DecodeResult.Rejected>().reason shouldContain "[1]"
            val key = Decoders.map(Decoders.integer, Decoders.integer).decode(entries(bulk("x") to integer(1)))
            key.shouldBeInstanceOf<DecodeResult.Rejected>().reason shouldContain "key 0"
            val value = Decoders.map(Decoders.text, Decoders.integer).decode(entries(bulk("x") to bulk("y")))
            value.shouldBeInstanceOf<DecodeResult.Rejected>().reason shouldContain "value 0"
            val textToInteger = Decoders.map(Decoders.text, Decoders.integer)
            textToInteger.decode(elements(bulk("a"))).shouldBeInstanceOf<DecodeResult.Rejected>()
            val integers = Decoders.list(Decoders.integer)
            integers.decode(integer(1)).shouldBeInstanceOf<DecodeResult.Rejected>()
            val identity = Decoders.mapped(Decoders.integer) { value -> value }
            identity.decode(bulk("x")).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("read items and entries of every aggregate") {
            Decoders.itemsOf(integer(1)) shouldBe null
            Decoders.entriesOf(integer(1)) shouldBe null
            Decoders.entriesOf(elements(integer(1), integer(2), integer(THREE))) shouldBe null
        }
    }

    context("maps whose fields collide") {
        test("decode in time that grows with the number of fields and not with its square") {
            val names = collidingNames(COLLIDING_BLOCKS)
            names.map(ByteString::hashCode).distinct().size shouldBe 1
            val fields = names.map { name -> ReplyEntry(key = Reply.Bulk(name), value = Reply.Bulk(name)) }
            val reply = Reply.Entries(fields)
            val value = Decoders.mapped(Decoders.bytes, ::Value)
            val key = Decoders.mapped(Decoders.bytes, ::Key)
            val elapsed = measureTime {
                sizeOf(Decoders.map(value, value).decode(reply)) shouldBe names.size
                sizeOf(Decoders.map(key, value).decode(reply)) shouldBe names.size
            }
            elapsed shouldBeLessThan COLLIDING_BUDGET
        }
    }

    context("replies") {
        test("never show their content") {
            listOf(
                Reply.Status(HIDDEN),
                Reply.Error("ERR $HIDDEN"),
                bulk(HIDDEN),
                Reply.Verbatim(format = "txt", text = HIDDEN),
                Reply.BigNumber(HIDDEN),
                elements(bulk(HIDDEN)),
                Reply.Members(listOf(bulk(HIDDEN))),
                entries(bulk(HIDDEN) to bulk(HIDDEN)),
                Reply.Push(listOf(bulk(HIDDEN))),
            ).forEach { reply -> reply.toString() shouldNotContain HIDDEN }
            Reply.Integer(1).toString() shouldBe "Integer"
            Reply.Bool(true).toString() shouldBe "Bool"
            Reply.Decimal(1.0).toString() shouldBe "Decimal"
        }

        test("escape the text a server chose before they show it") {
            val hostile = "8\n\u001b[31m"
            val shown = listOf(
                Reply.Verbatim(format = hostile, text = "t").toString(),
                ServerInfo(version = hostile, mode = hostile, role = hostile, protocol = Protocol.Resp3).toString(),
            )
            shown.forEach { text ->
                text shouldNotContain "\n"
                text shouldNotContain "\u001b"
            }
        }

        test("are equal by content") {
            Reply.Verbatim(format = "txt", text = "a") shouldBe Reply.Verbatim(format = "txt", text = "a")
            Reply.Decimal(Double.NaN) shouldBe Reply.Decimal(Double.NaN)
            Reply.Error("ERR x").hashCode() shouldBe Reply.Error("ERR x").hashCode()
            ReplyEntry(key = Reply.Nil, value = Reply.Nil).hashCode() shouldBe
                ReplyEntry(key = Reply.Nil, value = Reply.Nil).hashCode()
            DecodeResult.Decoded(1).toString() shouldBe "Decoded"
            DecodeResult.Rejected("r").toString() shouldBe "Rejected(r)"
        }
    }
})
