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
import com.davils.kredis.core.fixture.TrickledInput
import com.davils.kredis.core.fixture.replies
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.core.reply.ReplyLimits
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.cyrillic
import io.kotest.property.arbitrary.egyptianHieroglyphs
import io.kotest.property.arbitrary.hiragana
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.Buffer
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.io.readByteArray
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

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

private const val CHUNKS: Int = 7
private const val SHALLOW: Int = 4
private const val FEW: Long = 8L

private fun depthOf(reply: Reply): Int {
    val entries = Decoders.entriesOf(reply).orEmpty()
    val children = Decoders.itemsOf(reply).orEmpty() + entries.flatMap { entry -> listOf(entry.key, entry.value) }
    val deepest = children.maxOfOrNull(::depthOf) ?: return 0
    return deepest + 1
}

private val CRLF: String = charArrayOf('\r', '\n').concatToString()

private const val REPLY_BYTES: Long = 200L
private const val WIDE_CHARACTERS: Int = 20
private const val TAIL: Int = 4
private const val MOST_WIDE: Int = 16

private const val WIDE_ELEMENTS: Int = 3

private val wideTexts: Arb<String> = Arb.choice(
    Arb.string(0..MOST_WIDE, Codepoint.cyrillic()),
    Arb.string(0..MOST_WIDE, Codepoint.hiragana()),
    Arb.string(0..MOST_WIDE, Codepoint.egyptianHieroglyphs()),
)

private val wideStatuses: Arb<Reply> = wideTexts.map(Reply::Status)

private const val TRICKLED_LINE: Int = 256 * 1_024
private val TRICKLE_BUDGET: Duration = 3.seconds

private fun wideReply(tail: Int): String {
    val wide = "+" + "\u4e00".repeat(WIDE_CHARACTERS) + CRLF
    return "*${WIDE_ELEMENTS + 1}$CRLF" + wide.repeat(WIDE_ELEMENTS) + "+" + "a".repeat(tail) + CRLF
}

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

        test("count the bytes of multibyte text as they arrive and refuse one byte past the limit") {
            val limits = limitsOf {
                maxLineLength = SMALL
                maxReplyBytes = REPLY_BYTES
            }
            val bytes = wideReply(TAIL).encodeToByteArray()
            bytes.size shouldBe REPLY_BYTES.toInt()
            readOf(wideReply(TAIL), limits).shouldBeInstanceOf<RespRead.Frame>()
            readOf(wideReply(TAIL + 1), limits).shouldBeInstanceOf<RespRead.Malformed>()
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

    context("malformed input") {
        test("is refused when a header alone exceeds the budget of the reply") {
            val limits = limitsOf {
                maxLineLength = SMALL
                maxReplyBytes = SMALL.toLong()
            }
            val statuses = "*2$CRLF+" + "a".repeat(40) + "$CRLF+" + "b".repeat(40) + CRLF
            readOf(statuses, limits).shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("is refused when the attributes before a reply are malformed") {
            readOf("|x$CRLF+value$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("|1$CRLF?$CRLF").shouldBeInstanceOf<RespRead.Malformed>()
        }

        test("is refused when a line ends with a bare line feed") {
            readOf("\n").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("$1${CRLF}aXY").shouldBeInstanceOf<RespRead.Malformed>()
            readOf("$1${CRLF}a\rY").shouldBeInstanceOf<RespRead.Malformed>()
        }
    }

    context("input that trickles in") {
        test("finds the end of a long line a byte at a time in time that grows with its length") {
            val limits = limitsOf { maxLineLength = TRICKLED_LINE + 2 }
            val line = "+" + "a".repeat(TRICKLED_LINE - 1) + CRLF
            val reader = RespReader(TrickledInput(line.encodeToByteArray()), limits)
            val elapsed = measureTime { reader.read().shouldBeInstanceOf<RespRead.Frame>() }
            elapsed shouldBeLessThan TRICKLE_BUDGET
        }
    }

    context("any input") {
        test("reads back every reply the encoder writes, however the bytes arrive") {
            checkAll(replies(), Arb.int(1..CHUNKS)) { reply, chunk ->
                val read = RespReader(DrainedInput(encoded(reply), chunk), limitsOf()).read()
                read.shouldBeInstanceOf<RespRead.Frame>().reply shouldBe reply
            }
        }

        test("ends a reply that is cut short instead of making one up") {
            checkAll(replies(), Arb.int(0..Int.MAX_VALUE)) { reply, cut ->
                val bytes = encoded(reply)
                val prefix = bytes.copyOf(cut % bytes.size)
                val read = RespReader(DrainedInput(prefix), limitsOf()).read()
                read.shouldBeInstanceOf<RespRead.Ended>()
            }
        }

        test("spends exactly the bytes of the wire on every reply, however wide its characters") {
            checkAll(Arb.choice(replies(), wideStatuses)) { reply ->
                val bytes = encoded(reply)
                val reader = RespReader(DrainedInput(bytes), limitsOf())
                reader.read().shouldBeInstanceOf<RespRead.Frame>().reply shouldBe reply
                reader.size shouldBe bytes.size.toLong()
            }
        }

        test("never throws on bytes an attacker chose") {
            checkAll(Arb.byteArray(Arb.int(0..SMALL), Arb.byte()), Arb.int(1..CHUNKS)) { bytes, chunk ->
                RespReader(DrainedInput(bytes, chunk), limitsOf { maxDepth = SHALLOW }).read()
            }
            checkAll(replies(), Arb.int(0..Int.MAX_VALUE), Arb.byte()) { reply, position, byte ->
                val bytes = encoded(reply)
                bytes[position % bytes.size] = byte
                RespReader(DrainedInput(bytes), limitsOf { maxElements = FEW }).read()
            }
        }

        test("keeps every reply it reads within the limits") {
            val limits = limitsOf {
                maxDepth = 1
                maxElements = SHALLOW.toLong()
            }
            checkAll(replies()) { reply ->
                val read = RespReader(DrainedInput(encoded(reply)), limits).read()
                val kept = (read as? RespRead.Frame)?.reply ?: Reply.Nil
                depthOf(kept) shouldBeLessThanOrEqual 1
            }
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
