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
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.entries
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldBeRefused
import com.davils.kredis.commands.fixture.success
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val ID: String = "1-0"
private const val GROUP: String = "workers"
private const val GROUP_WORD: String = "GROUP"
private const val CONSUMER: String = "w1"
private const val STREAMS: String = "STREAMS"
private const val XPENDING: String = "XPENDING"
private const val XGROUP: String = "XGROUP"
private const val XREADGROUP: String = "XREADGROUP"
private const val IDLE: Long = 5
private const val IDLE_TEXT: String = "5"
private const val COUNT: String = "COUNT"
private const val BLOCK: String = "BLOCK"
private const val XREAD: String = "XREAD"
private const val LATEST: String = "$"
private const val ZERO_ID: String = "0-0"
private const val UNDELIVERED: String = ">"

private val STREAM_ID: StreamId = StreamId(ID)
private val ENTRY: StreamEntry = StreamEntry(STREAM_ID, mapOf(VALUE_X to VALUE_Y))
private val ENTRY_REPLY = elements(bulk(ID), elements(bulk(X), bulk(Y)))
private val MESSAGES: StreamMessages = StreamMessages(KEY_A, listOf(ENTRY))

class StreamsTest : FunSpec({
    context("appending and trimming") {
        test("adds entries with automatic and explicit ids") {
            recorded(Streams.add(KEY_A, mapOf(VALUE_X to VALUE_Y)), bulk(ID)) shouldBe
                Recorded(listOf("XADD", A, "*", X, Y), success(STREAM_ID))
            recorded(
                Streams.add(
                    key = KEY_A,
                    fields = mapOf(VALUE_X to VALUE_Y),
                    id = STREAM_ID,
                    trim = StreamTrim.MaxLength(1, isApproximate = true),
                    isCreating = false,
                ),
                NIL,
            ) shouldBe Recorded(listOf("XADD", A, "NOMKSTREAM", "MAXLEN", "~", ONE, ID, X, Y), success(null))
        }

        test("trims, deletes and measures") {
            recorded(Streams.trim(KEY_A, StreamTrim.MinId(STREAM_ID)), integer(1)).words shouldBe
                listOf("XTRIM", A, "MINID", "=", ID)
            recorded(Streams.delete(KEY_A, listOf(STREAM_ID)), integer(1)).words shouldBe listOf("XDEL", A, ID)
            recorded(Streams.length(KEY_A), integer(1)).result shouldBe success(1L)
        }
    }

    context("reading") {
        test("ranges forwards and backwards") {
            recorded(Streams.range(KEY_A), elements(ENTRY_REPLY)) shouldBe
                Recorded(listOf("XRANGE", A, "-", "+"), success(listOf(ENTRY)))
            recorded(Streams.reverseRange(KEY_A, count = 1), elements()).words shouldBe
                listOf("XREVRANGE", A, "+", "-", COUNT, ONE)
            recorded(Streams.reverseRange(KEY_A), elements()).words shouldBe listOf("XREVRANGE", A, "+", "-")
        }

        test("reads streams from RESP3 maps and RESP2 arrays") {
            val streams = mapOf(KEY_A to StreamId.ZERO)

            recorded(Streams.read(streams, count = 2), entries(bulk(A) to elements(ENTRY_REPLY))) shouldBe
                Recorded(listOf(XREAD, COUNT, TWO, STREAMS, A, ZERO_ID), success(listOf(MESSAGES)))
            recorded(Streams.read(streams), elements(elements(bulk(A), elements(ENTRY_REPLY)))).result shouldBe
                success(listOf(MESSAGES))
            recorded(Streams.read(streams), NIL).result shouldBe success(emptyList())
        }

        test("treats deleted entries as entries without fields") {
            recorded(Streams.range(KEY_A), elements(elements(bulk(ID), NIL))).result shouldBe
                success(listOf(StreamEntry(STREAM_ID, emptyMap())))
        }

        test("blocks for a while or forever") {
            val streams = mapOf(KEY_A to StreamId.LATEST, KEY_B to StreamId.LATEST)

            recorded(Streams.blockingRead(streams, 1.milliseconds, count = 1), NIL).words shouldBe
                listOf(XREAD, COUNT, ONE, BLOCK, ONE, STREAMS, A, B, LATEST, LATEST)
            recorded(Streams.blockingRead(streams, Duration.INFINITE), NIL).words shouldBe
                listOf(XREAD, BLOCK, ZERO, STREAMS, A, B, LATEST, LATEST)
            Streams.blockingRead(streams, 1.milliseconds).timeout shouldBe 1.milliseconds
        }
    }

    context("consumer groups") {
        test("manages groups and consumers") {
            recorded(Streams.createGroup(KEY_A, GROUP, isCreatingStream = true)).words shouldBe
                listOf(XGROUP, "CREATE", A, GROUP, LATEST, "MKSTREAM")
            recorded(Streams.createGroup(KEY_A, GROUP, STREAM_ID)).words shouldBe listOf(XGROUP, "CREATE", A, GROUP, ID)
            recorded(Streams.destroyGroup(KEY_A, GROUP), integer(1)) shouldBe
                Recorded(listOf(XGROUP, "DESTROY", A, GROUP), success(true))
            recorded(Streams.setGroupId(KEY_A, GROUP, STREAM_ID)).words shouldBe listOf(XGROUP, "SETID", A, GROUP, ID)
            recorded(Streams.createConsumer(key = KEY_A, group = GROUP, consumer = CONSUMER), integer(1)).words shouldBe
                listOf(XGROUP, "CREATECONSUMER", A, GROUP, CONSUMER)
            recorded(Streams.deleteConsumer(key = KEY_A, group = GROUP, consumer = CONSUMER), integer(0)) shouldBe
                Recorded(listOf(XGROUP, "DELCONSUMER", A, GROUP, CONSUMER), success(0L))
        }

        test("reads as a consumer and acknowledges") {
            val streams = mapOf(KEY_A to StreamId.UNDELIVERED)

            recorded(
                Streams.readGroup(
                    group = GROUP,
                    consumer = CONSUMER,
                    streams = streams,
                    count = 1,
                    isAcknowledgedOnRead = true,
                ),
                NIL,
            ).words shouldBe
                listOf(XREADGROUP, GROUP_WORD, GROUP, CONSUMER, COUNT, ONE, "NOACK", STREAMS, A, UNDELIVERED)
            recorded(Streams.readGroup(group = GROUP, consumer = CONSUMER, streams = streams), NIL).words shouldBe
                listOf(XREADGROUP, GROUP_WORD, GROUP, CONSUMER, STREAMS, A, UNDELIVERED)
            recorded(
                Streams.blockingReadGroup(
                    group = GROUP,
                    consumer = CONSUMER,
                    streams = streams,
                    timeout = Duration.INFINITE,
                    count = 1,
                ),
                NIL,
            ).words shouldBe
                listOf(XREADGROUP, GROUP_WORD, GROUP, CONSUMER, COUNT, ONE, BLOCK, ZERO, STREAMS, A, UNDELIVERED)
            recorded(
                Streams.blockingReadGroup(
                    group = GROUP,
                    consumer = CONSUMER,
                    streams = streams,
                    timeout = 1.milliseconds,
                    isAcknowledgedOnRead = true,
                ),
                NIL,
            ).words shouldBe
                listOf(XREADGROUP, GROUP_WORD, GROUP, CONSUMER, "NOACK", BLOCK, ONE, STREAMS, A, UNDELIVERED)
            recorded(Streams.acknowledge(KEY_A, GROUP, listOf(STREAM_ID)), integer(1)).words shouldBe
                listOf("XACK", A, GROUP, ID)
        }

        test("summarises and lists pending entries") {
            val summary = elements(integer(1), bulk(ID), bulk(ID), elements(elements(bulk(CONSUMER), bulk(ONE))))
            val empty = elements(integer(0), NIL, NIL, NIL)
            val pending = elements(elements(bulk(ID), bulk(CONSUMER), integer(IDLE), integer(1)))

            recorded(Streams.pending(KEY_A, GROUP), summary) shouldBe Recorded(
                listOf(XPENDING, A, GROUP),
                success(
                    PendingSummary(
                        count = 1,
                        lowest = STREAM_ID,
                        highest = STREAM_ID,
                        consumers = mapOf(CONSUMER to 1L),
                    ),
                ),
            )
            recorded(Streams.pending(KEY_A, GROUP), empty).result shouldBe
                success(PendingSummary(count = 0, lowest = null, highest = null, consumers = emptyMap()))
            recorded(
                Streams.pendingEntries(
                    key = KEY_A,
                    group = GROUP,
                    count = 1,
                    consumer = CONSUMER,
                    minIdle = IDLE.milliseconds,
                ),
                pending,
            ) shouldBe Recorded(
                listOf(XPENDING, A, GROUP, "IDLE", IDLE_TEXT, "-", "+", ONE, CONSUMER),
                success(
                    listOf(PendingEntry(id = STREAM_ID, consumer = CONSUMER, idle = IDLE.milliseconds, deliveries = 1)),
                ),
            )
            recorded(Streams.pendingEntries(KEY_A, GROUP, count = 1), elements()).words shouldBe
                listOf(XPENDING, A, GROUP, "-", "+", ONE)
        }

        test("claims idle entries by id and automatically") {
            recorded(
                Streams.claim(
                    key = KEY_A,
                    group = GROUP,
                    consumer = CONSUMER,
                    minIdle = IDLE.milliseconds,
                    ids = listOf(STREAM_ID),
                ),
                elements(ENTRY_REPLY),
            ) shouldBe Recorded(listOf("XCLAIM", A, GROUP, CONSUMER, IDLE_TEXT, ID), success(listOf(ENTRY)))
            val claimed = elements(bulk(ZERO_ID), elements(ENTRY_REPLY), elements(bulk(ID)))
            recorded(
                Streams.autoClaim(
                    key = KEY_A,
                    group = GROUP,
                    consumer = CONSUMER,
                    minIdle = IDLE.milliseconds,
                    count = 1,
                ),
                claimed,
            ) shouldBe Recorded(
                listOf("XAUTOCLAIM", A, GROUP, CONSUMER, IDLE_TEXT, ZERO_ID, COUNT, ONE),
                success(AutoClaim(StreamId.ZERO, listOf(ENTRY), listOf(STREAM_ID))),
            )
        }

        test("describes the groups of a stream") {
            val group = entries(
                bulk("name") to bulk(GROUP),
                bulk("consumers") to integer(1),
                bulk("pending") to integer(0),
                bulk("last-delivered-id") to bulk(ID),
            )
            val expected = StreamGroup(name = GROUP, consumers = 1, pending = 0, lastDelivered = STREAM_ID)

            recorded(Streams.groups(KEY_A), elements(group)) shouldBe
                Recorded(listOf("XINFO", "GROUPS", A), success(listOf(expected)))
            recorded(Streams.groups(KEY_A), elements(entries(bulk("name") to bulk(GROUP)))).shouldBeRefused()
        }
    }

    context("malformed replies") {
        test("are refused") {
            val refused = listOf(
                recorded(Streams.range(KEY_A), elements(elements(bulk(ID)))),
                recorded(Streams.range(KEY_A), elements(elements(integer(1), NIL))),
                recorded(Streams.read(mapOf(KEY_A to STREAM_ID)), elements(elements(bulk(A)))),
                recorded(Streams.read(mapOf(KEY_A to STREAM_ID)), elements(elements(integer(1), elements()))),
                recorded(Streams.pending(KEY_A, GROUP), elements(integer(1))),
                recorded(Streams.pending(KEY_A, GROUP), elements(integer(1), NIL, NIL, elements(elements(bulk(X))))),
                recorded(
                    Streams.pending(KEY_A, GROUP),
                    elements(integer(1), NIL, NIL, elements(elements(bulk(X), bulk(X)))),
                ),
                recorded(
                    Streams.pending(KEY_A, GROUP),
                    elements(integer(1), NIL, NIL, elements(elements(integer(1), bulk(X)))),
                ),
                recorded(Streams.pendingEntries(KEY_A, GROUP, 1), elements(elements(bulk(ID)))),
                recorded(
                    Streams.autoClaim(key = KEY_A, group = GROUP, consumer = CONSUMER, minIdle = Duration.ZERO),
                    elements(bulk(ID)),
                ),
            )

            refused.forEach { recorded -> recorded.shouldBeRefused() }
        }
    }
})
