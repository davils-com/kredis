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

package com.davils.kredis.commands.stream

import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.SECRET_KEY
import com.davils.kredis.commands.fixture.SECRET_VALUE
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.core.reply.DecodeResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlin.time.Duration.Companion.milliseconds

private const val ID: String = "1-0"
private const val OTHER_ID: String = "2-0"
private const val NAME: String = "workers"
private const val OTHER_NAME: String = "readers"
private const val TOO_LONG: Int = 21

private val FIRST: StreamId = StreamId(ID)
private val SECOND: StreamId = StreamId(OTHER_ID)

class StreamValuesTest : FunSpec({
    context("entries and messages") {
        test("compare their ids, fields and keys and never show fields or keys") {
            val entry = StreamEntry(FIRST, mapOf(SECRET_VALUE to SECRET_VALUE))

            entry shouldEqualOnly StreamEntry(FIRST, mapOf(SECRET_VALUE to SECRET_VALUE))
            entry shouldDifferFrom listOf(
                StreamEntry(SECOND, mapOf(SECRET_VALUE to SECRET_VALUE)),
                StreamEntry(FIRST, mapOf(SECRET_VALUE to VALUE_X)),
            )
            StreamMessages(SECRET_KEY, listOf(entry)) shouldEqualOnly StreamMessages(SECRET_KEY, listOf(entry))
            StreamMessages(SECRET_KEY, listOf(entry)) shouldDifferFrom listOf(
                StreamMessages(KEY_A, listOf(entry)),
                StreamMessages(SECRET_KEY, emptyList()),
            )
            FIRST.toString() shouldBe ID
        }
    }

    context("ids") {
        test("escape text that forges a line or controls a terminal") {
            val forged = StreamId("1-0\nforged\u001b[2J")
            forged.text shouldBe "1-0\nforged\u001b[2J"
            forged.toString() shouldNotContain "\n"
            forged.toString() shouldNotContain "\u001b"
            StreamId.LATEST.toString() shouldBe "$"
        }

        test("are read from the server only as milliseconds and a sequence") {
            listOf("0-0", "1700000000000-0", "18446744073709551615-18446744073709551615").forEach { text ->
                StreamDecoders.id.decode(bulk(text)) shouldBe DecodeResult.Decoded(StreamId(text))
            }
            val refused = listOf("", "1", "-", "1-", "-1", "1-2-3", "*", "$", ">", "+", "1-0\n", "1-0 ", "a-b", "١-٠")
            (refused + ("1".repeat(TOO_LONG) + "-0")).forEach { text ->
                StreamDecoders.id.decode(bulk(text)).shouldBeInstanceOf<DecodeResult.Rejected>()
            }
        }

        test("never let hostile server text through") {
            checkAll(Arb.string()) { text ->
                val decoded = StreamDecoders.id.decode(bulk(text))
                val isId = text.matches(Regex("[0-9]{1,20}-[0-9]{1,20}"))
                (decoded is DecodeResult.Decoded) shouldBe isId
            }
        }
    }

    context("trims") {
        test("compare their bound and their precision") {
            StreamTrim.MaxLength(1) shouldEqualOnly StreamTrim.MaxLength(1)
            StreamTrim.MaxLength(1) shouldDifferFrom listOf(
                StreamTrim.MaxLength(2),
                StreamTrim.MaxLength(1, isApproximate = true),
            )
            StreamTrim.MinId(FIRST) shouldEqualOnly StreamTrim.MinId(FIRST)
            StreamTrim.MinId(FIRST) shouldDifferFrom listOf(
                StreamTrim.MinId(SECOND),
                StreamTrim.MinId(FIRST, isApproximate = true),
            )
        }
    }

    context("groups and pending entries") {
        test("compare every property") {
            StreamGroup(
                name = NAME,
                consumers = 1,
                pending = 1,
                lastDelivered = FIRST,
            ) shouldEqualOnly StreamGroup(name = NAME, consumers = 1, pending = 1, lastDelivered = FIRST)
            StreamGroup(name = NAME, consumers = 1, pending = 1, lastDelivered = FIRST) shouldDifferFrom listOf(
                StreamGroup(name = OTHER_NAME, consumers = 1, pending = 1, lastDelivered = FIRST),
                StreamGroup(name = NAME, consumers = 2, pending = 1, lastDelivered = FIRST),
                StreamGroup(name = NAME, consumers = 1, pending = 2, lastDelivered = FIRST),
                StreamGroup(name = NAME, consumers = 1, pending = 1, lastDelivered = SECOND),
            )
            PendingEntry(
                id = FIRST,
                consumer = NAME,
                idle = 1.milliseconds,
                deliveries = 1,
            ) shouldEqualOnly PendingEntry(id = FIRST, consumer = NAME, idle = 1.milliseconds, deliveries = 1)
            PendingEntry(id = FIRST, consumer = NAME, idle = 1.milliseconds, deliveries = 1) shouldDifferFrom listOf(
                PendingEntry(id = SECOND, consumer = NAME, idle = 1.milliseconds, deliveries = 1),
                PendingEntry(id = FIRST, consumer = OTHER_NAME, idle = 1.milliseconds, deliveries = 1),
                PendingEntry(id = FIRST, consumer = NAME, idle = 2.milliseconds, deliveries = 1),
                PendingEntry(id = FIRST, consumer = NAME, idle = 1.milliseconds, deliveries = 2),
            )
        }

        test("summaries and claims compare every property") {
            val consumers = mapOf(NAME to 1L)

            PendingSummary(
                count = 1,
                lowest = FIRST,
                highest = SECOND,
                consumers = consumers,
            ) shouldEqualOnly PendingSummary(count = 1, lowest = FIRST, highest = SECOND, consumers = consumers)
            PendingSummary(count = 1, lowest = FIRST, highest = SECOND, consumers = consumers) shouldDifferFrom listOf(
                PendingSummary(count = 2, lowest = FIRST, highest = SECOND, consumers = consumers),
                PendingSummary(count = 1, lowest = SECOND, highest = SECOND, consumers = consumers),
                PendingSummary(count = 1, lowest = FIRST, highest = FIRST, consumers = consumers),
                PendingSummary(count = 1, lowest = FIRST, highest = SECOND, consumers = emptyMap()),
                PendingSummary(count = 1, lowest = null, highest = SECOND, consumers = consumers),
                PendingSummary(count = 1, lowest = FIRST, highest = null, consumers = consumers),
            )
            PendingSummary(
                count = 0,
                lowest = null,
                highest = null,
                consumers = emptyMap(),
            ) shouldEqualOnly PendingSummary(count = 0, lowest = null, highest = null, consumers = emptyMap())
            PendingSummary(count = 0, lowest = null, highest = null, consumers = emptyMap()) shouldDifferFrom listOf(
                PendingSummary(count = 0, lowest = FIRST, highest = null, consumers = emptyMap()),
                PendingSummary(count = 0, lowest = null, highest = FIRST, consumers = emptyMap()),
            )
            AutoClaim(FIRST, emptyList(), listOf(SECOND)) shouldEqualOnly AutoClaim(FIRST, emptyList(), listOf(SECOND))
            AutoClaim(FIRST, emptyList(), listOf(SECOND)) shouldDifferFrom listOf(
                AutoClaim(SECOND, emptyList(), listOf(SECOND)),
                AutoClaim(FIRST, listOf(StreamEntry(FIRST, emptyMap())), listOf(SECOND)),
                AutoClaim(FIRST, emptyList(), emptyList()),
            )
        }
    }
})
