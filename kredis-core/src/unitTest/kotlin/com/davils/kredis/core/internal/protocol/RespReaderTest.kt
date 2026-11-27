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

package com.davils.kredis.core.internal.protocol

import com.davils.kredis.core.fixture.DrainedInput
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.core.reply.ReplyLimits
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.Buffer
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.io.readByteArray

private const val SMALL: Int = 64
private const val NEGATIVE: Long = -42L
private const val HALVES: Double = 1.5

private fun limitsOf(configure: ReplyLimitsBuilder.() -> Unit = {}): ReplyLimits {
    val builder = ReplyLimitsBuilder()
    builder.configure()
    return builder.build()
}

private suspend fun readOf(text: String, limits: ReplyLimits = limitsOf(), chunk: Int = Int.MAX_VALUE): RespRead =
    RespReader(DrainedInput(text.encodeToByteArray(), chunk), limits).read()

private suspend fun replyOf(text: String, chunk: Int = Int.MAX_VALUE): Reply =
    readOf(text, chunk = chunk).shouldBeInstanceOf<RespRead.Frame>().reply

private fun encoded(reply: Reply): ByteArray {
    val sink = Buffer()
    RespEncoder.encode(reply, sink)
    return sink.readByteArray()
}

private val CRLF: String = charArrayOf('\r', '\n').concatToString()

class RespReaderTest : FunSpec({
    context("scalars") {
        test("are read in every type of RESP3") {
            replyOf("+OK$CRLF") shouldBe Reply.Status("OK")
            replyOf("-ERR bad$CRLF") shouldBe Reply.Error("ERR bad")
            replyOf(":$NEGATIVE$CRLF") shouldBe Reply.Integer(NEGATIVE)
            replyOf("$3${CRLF}abc$CRLF") shouldBe Reply.Bulk("abc".encodeToByteString())
            replyOf("$-1$CRLF") shouldBe Reply.Nil
            replyOf("_$CRLF") shouldBe Reply.Nil
            replyOf("#t$CRLF") shouldBe Reply.Bool(true)
            replyOf("#f$CRLF") shouldBe Reply.Bool(false)
            replyOf(",$HALVES$CRLF") shouldBe Reply.Decimal(HALVES)
            replyOf(",-inf$CRLF") shouldBe Reply.Decimal(Double.NEGATIVE_INFINITY)
            val notANumber = replyOf(",nan$CRLF").shouldBeInstanceOf<Reply.Decimal>()
            notANumber.value.isNaN() shouldBe true
            replyOf("(12345678901234567890$CRLF") shouldBe Reply.BigNumber("12345678901234567890")
            replyOf("!9${CRLF}ERR inner$CRLF") shouldBe Reply.Error("ERR inner")
            replyOf("=8${CRLF}txt:some$CRLF") shouldBe Reply.Verbatim(format = "txt", text = "some")
            replyOf("=2${CRLF}ab$CRLF") shouldBe Reply.Verbatim(format = "", text = "ab")
        }

        test("refuse malformed numbers, booleans and markers") {
            readOf(":x$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("#x$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf(",1e$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf(",Infinity$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("(12a$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("?$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf(CRLF).shouldBeInstanceOf<RespRead.Malformed>()
            readOf("+OK\n").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("$3${CRLF}abcX$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("\$x$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("$-2$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("survive input that arrives a byte at a time") {
            replyOf("$5${CRLF}hello$CRLF", chunk = 1) shouldBe Reply.Bulk("hello".encodeToByteString())
        }

        test("end when the input ends in the middle of a reply") {
            readOf("$5${CRLF}hel").shouldBeInstanceOf<RespRead.Ended>()
            readOf("+O").shouldBeInstanceOf<RespRead.Ended>()
        }
    }

    context("aggregates") {
        test("are read nested") {
            val reply = replyOf("*2$CRLF:1$CRLF*1$CRLF+a$CRLF")
            reply shouldBe Reply.Elements(listOf(Reply.Integer(1), Reply.Elements(listOf(Reply.Status("a")))))
            replyOf("~1$CRLF:1$CRLF") shouldBe Reply.Members(listOf(Reply.Integer(1)))
            replyOf(">1$CRLF+x$CRLF") shouldBe Reply.Push(listOf(Reply.Status("x")))
            replyOf("*-1$CRLF") shouldBe Reply.Nil
        }

        test("read maps as entries") {
            replyOf("%1$CRLF+k$CRLF:2$CRLF") shouldBe
                Reply.Entries(listOf(ReplyEntry(key = Reply.Status("k"), value = Reply.Integer(2))))
        }

        test("skip attributes before the reply they describe") {
            replyOf("|1$CRLF+ttl$CRLF:3$CRLF+value$CRLF") shouldBe Reply.Status("value")
        }
    }

    context("limits") {
        test("allow a bulk string at its limit and refuse one past it") {
            val limits = limitsOf { maxBulkLength = 3 }
            readOf("$3${CRLF}abc$CRLF", limits).shouldBeInstanceOf<RespRead.Frame>()
            readOf("$4${CRLF}abcd$CRLF", limits).shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("allow an aggregate at its limit and refuse one past it") {
            val limits = limitsOf { maxAggregateSize = 2 }
            readOf("*2$CRLF:1$CRLF:2$CRLF", limits).shouldBeInstanceOf<RespRead.Frame>()
            readOf("*3$CRLF:1$CRLF:2$CRLF:3$CRLF", limits).shouldBeInstanceOf<RespRead.Malformed>()
            readOf("%2$CRLF:1$CRLF:2$CRLF:3$CRLF:4$CRLF", limitsOf { maxAggregateSize = 1 })
                .shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("allow nesting at its limit and refuse one level more") {
            val limits = limitsOf { maxDepth = 2 }
            readOf("*1$CRLF*1$CRLF:1$CRLF", limits).shouldBeInstanceOf<RespRead.Frame>()
            readOf("*1$CRLF*1$CRLF*1$CRLF:1$CRLF", limits).shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("allow a line at its limit and refuse one past it") {
            val limits = limitsOf { maxLineLength = SMALL }
            readOf("+" + "a".repeat(SMALL - 2) + CRLF, limits).shouldBeInstanceOf<RespRead.Frame>()
            readOf("+" + "a".repeat(SMALL) + CRLF, limits).shouldBeInstanceOf<RespRead.Malformed>()
            readOf("+" + "a".repeat(SMALL * 2), limits, chunk = 1).shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("count the elements of the whole reply") {
            val limits = limitsOf { maxElements = 3 }
            readOf("*1$CRLF*2$CRLF:1$CRLF:2$CRLF", limits).shouldBeInstanceOf<RespRead.Frame>()
            readOf("*2$CRLF*2$CRLF:1$CRLF:2$CRLF:3$CRLF", limits).shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("count the bytes of the whole reply") {
            val limits = limitsOf {
                maxLineLength = SMALL
                maxReplyBytes = SMALL.toLong() + 16
            }
            val small = "*1$CRLF$" + "8$CRLF" + "a".repeat(8) + CRLF
            readOf(small, limits).shouldBeInstanceOf<RespRead.Frame>()
            val large = "*2$CRLF$40$CRLF" + "a".repeat(40) + "$CRLF$40$CRLF" + "b".repeat(40) + CRLF
            readOf(large, limits).shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("start every reply with a fresh budget") {
            val limits = limitsOf { maxElements = 2 }
            val reader = RespReader(
                DrainedInput("*2$CRLF:1$CRLF:2$CRLF*2$CRLF:3$CRLF:4$CRLF".encodeToByteArray()),
                limits,
            )
            reader.read().shouldBeInstanceOf<RespRead.Frame>()
            reader.read().shouldBeInstanceOf<RespRead.Frame>()
        }
    }

    context("the encoder") {
        test("writes what the reader reads back") {
            val replies = listOf(
                Reply.Status("OK"),
                Reply.Error("ERR x"),
                Reply.Integer(7),
                Reply.Bulk("b".encodeToByteString()),
                Reply.Verbatim(format = "txt", text = "v"),
                Reply.Nil,
                Reply.Bool(true),
                Reply.Bool(false),
                Reply.Decimal(2.5),
                Reply.Decimal(Double.POSITIVE_INFINITY),
                Reply.BigNumber("-1"),
                Reply.Elements(listOf(Reply.Integer(1))),
                Reply.Members(listOf(Reply.Integer(2))),
                Reply.Push(listOf(Reply.Integer(3))),
                Reply.Entries(listOf(ReplyEntry(key = Reply.Status("k"), value = Reply.Nil))),
            )
            replies.forEach { reply ->
                val read = RespReader(DrainedInput(encoded(reply)), limitsOf()).read()
                read.shouldBeInstanceOf<RespRead.Frame>().reply shouldBe reply
            }
            val nan = RespReader(DrainedInput(encoded(Reply.Decimal(Double.NaN))), limitsOf()).read()
            val decimal = nan.shouldBeInstanceOf<RespRead.Frame>().reply
            decimal
                .shouldBeInstanceOf<Reply.Decimal>()
                .value
                .isNaN() shouldBe
                true
        }
    }
})
