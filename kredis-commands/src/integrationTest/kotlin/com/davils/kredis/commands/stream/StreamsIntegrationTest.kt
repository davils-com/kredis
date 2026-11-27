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

import com.davils.kredis.commands.fixture.blocked
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

private const val KEY: String = "stream"
private const val GROUP: String = "workers"
private const val FIRST_CONSUMER: String = "first"
private const val SECOND_CONSUMER: String = "second"
private const val THREE: Long = 3

private val FIELD: Value = Value.of("field")
private val ONE_ID: StreamId = StreamId("1-1")
private val TWO_ID: StreamId = StreamId("1-2")
private val THREE_ID: StreamId = StreamId("1-3")
private val IDS: List<StreamId> = listOf(ONE_ID, TWO_ID, THREE_ID)
private val SHORT = 100.milliseconds

private fun entryOf(id: StreamId): StreamEntry = StreamEntry(id, mapOf(FIELD to Value.of(id.text)))

private fun readOf(consumer: String, streams: Map<Key, StreamId>, count: Long? = null): Command<List<StreamMessages>> =
    Streams.readGroup(group = GROUP, consumer = consumer, streams = streams, count = count)

private suspend fun filled(client: Client, key: Key) {
    IDS.forEach { id -> client.execute(Streams.add(key, mapOf(FIELD to Value.of(id.text)), id = id)).value() }
}

class StreamsIntegrationTest : FunSpec({
    context("streams with groups, pending entries and claims").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("adds, ranges, trims and deletes entries over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Streams.add(key, mapOf(FIELD to FIELD), isCreating = false)).value() shouldBe null
                    filled(client, key)
                    val automatic = client.execute(Streams.add(key, mapOf(FIELD to FIELD))).value()
                    automatic.shouldNotBeNull()
                    client.execute(Streams.length(key)).value() shouldBe THREE + 1
                    client.execute(Streams.range(key, end = THREE_ID)).value() shouldBe IDS.map(::entryOf)
                    val reversed = Streams.reverseRange(key, end = THREE_ID, count = 2)
                    client.execute(reversed).value() shouldBe listOf(entryOf(THREE_ID), entryOf(TWO_ID))
                    client.execute(Streams.delete(key, listOf(automatic))).value() shouldBe 1L
                    client.execute(Streams.trim(key, StreamTrim.MinId(TWO_ID))).value() shouldBe 1L
                    val capped = Streams.add(key, mapOf(FIELD to FIELD), trim = StreamTrim.MaxLength(1))
                    val last = client.execute(capped).value()
                    val kept = StreamEntry(last.shouldNotBeNull(), mapOf(FIELD to FIELD))
                    client.execute(Streams.range(key)).value() shouldBe listOf(kept)
                    client.execute(Streams.range(unique(KEY))).value() shouldBe emptyList()
                }
            }

            test("reads one or more streams with and without blocking over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val empty = unique(KEY)
                    filled(client, key)
                    val read = Streams.read(mapOf(key to ONE_ID, empty to StreamId.ZERO), count = 1)
                    client.execute(read).value() shouldBe listOf(StreamMessages(key, listOf(entryOf(TWO_ID))))
                    client.execute(Streams.read(mapOf(empty to StreamId.ZERO))).value() shouldBe emptyList()
                    val waited = Streams.blockingRead(mapOf(key to THREE_ID), SHORT)
                    client.blocked(waited) shouldBe emptyList()
                    val ready = Streams.blockingRead(mapOf(key to TWO_ID), SHORT)
                    client.blocked(ready) shouldBe listOf(StreamMessages(key, listOf(entryOf(THREE_ID))))
                }
            }

            test("reads through groups and acknowledges entries over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val group = Streams.createGroup(
                        key = key,
                        group = GROUP,
                        id = StreamId.ZERO,
                        isCreatingStream = true,
                    )
                    client.execute(group).value()
                    val other = unique(KEY)
                    filled(client, other)
                    client.execute(Streams.groups(other)).value() shouldBe emptyList()
                    filled(client, key)
                    val created = Streams.createConsumer(key = key, group = GROUP, consumer = SECOND_CONSUMER)
                    client.execute(created).value() shouldBe true
                    client.execute(created).value() shouldBe false
                    val first = readOf(FIRST_CONSUMER, mapOf(key to StreamId.UNDELIVERED), count = 2)
                    client.execute(first).value() shouldBe
                        listOf(StreamMessages(key, listOf(entryOf(ONE_ID), entryOf(TWO_ID))))
                    val rest = Streams.blockingReadGroup(
                        group = GROUP,
                        consumer = SECOND_CONSUMER,
                        streams = mapOf(key to StreamId.UNDELIVERED),
                        timeout = SHORT,
                    )
                    client.blocked(rest) shouldBe listOf(StreamMessages(key, listOf(entryOf(THREE_ID))))
                    client.blocked(rest) shouldBe emptyList()
                    val history = readOf(FIRST_CONSUMER, mapOf(key to StreamId.ZERO))
                    client.execute(history).value() shouldBe
                        listOf(StreamMessages(key, listOf(entryOf(ONE_ID), entryOf(TWO_ID))))
                    client.execute(Streams.acknowledge(key, GROUP, listOf(ONE_ID, ONE_ID))).value() shouldBe 1L
                    val groups = client.execute(Streams.groups(key)).value()
                    groups shouldBe listOf(
                        StreamGroup(name = GROUP, consumers = 2, pending = 2, lastDelivered = THREE_ID),
                    )
                    client.execute(Streams.setGroupId(key, GROUP, StreamId.ZERO)).value()
                    val reset = client.execute(Streams.groups(key)).value()
                    reset.single().lastDelivered shouldBe StreamId.ZERO
                    val deleted = Streams.deleteConsumer(key = key, group = GROUP, consumer = SECOND_CONSUMER)
                    client.execute(deleted).value() shouldBe 1L
                    client.execute(Streams.destroyGroup(key, GROUP)).value() shouldBe true
                    client.execute(Streams.destroyGroup(key, GROUP)).value() shouldBe false
                }
            }

            test("summarises and lists the pending entries of a group over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    filled(client, key)
                    client.execute(Streams.createGroup(key, GROUP, StreamId.ZERO)).value()
                    client.execute(Streams.pending(key, GROUP)).value() shouldBe
                        PendingSummary(count = 0, lowest = null, highest = null, consumers = emptyMap())
                    val undelivered = mapOf(key to StreamId.UNDELIVERED)
                    client.execute(readOf(FIRST_CONSUMER, undelivered, count = 1)).value()
                    client.execute(readOf(SECOND_CONSUMER, undelivered)).value()
                    client.execute(Streams.pending(key, GROUP)).value() shouldBe PendingSummary(
                        count = THREE,
                        lowest = ONE_ID,
                        highest = THREE_ID,
                        consumers = mapOf(FIRST_CONSUMER to 1L, SECOND_CONSUMER to 2L),
                    )
                    val entries = client.execute(Streams.pendingEntries(key, GROUP, count = 10)).value()
                    entries.map { entry -> entry.id to entry.consumer } shouldBe listOf(
                        ONE_ID to FIRST_CONSUMER,
                        TWO_ID to SECOND_CONSUMER,
                        THREE_ID to SECOND_CONSUMER,
                    )
                    entries.map(PendingEntry::deliveries) shouldBe listOf(1L, 1L, 1L)
                    val mine = Streams.pendingEntries(
                        key = key,
                        group = GROUP,
                        count = 10,
                        start = TWO_ID,
                        consumer = SECOND_CONSUMER,
                        minIdle = Duration.ZERO,
                    )
                    val owned = client.execute(mine).value()
                    owned.map(PendingEntry::id) shouldBe listOf(TWO_ID, THREE_ID)
                    val idle = Streams.pendingEntries(key = key, group = GROUP, count = 10, minIdle = 1.hours)
                    client.execute(idle).value() shouldBe emptyList()
                }
            }

            test("claims pending entries by hand and automatically over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    filled(client, key)
                    client.execute(Streams.createGroup(key, GROUP, StreamId.ZERO)).value()
                    val delivered = readOf(FIRST_CONSUMER, mapOf(key to StreamId.UNDELIVERED))
                    client.execute(delivered).value()
                    val claimed = Streams.claim(
                        key = key,
                        group = GROUP,
                        consumer = SECOND_CONSUMER,
                        minIdle = Duration.ZERO,
                        ids = listOf(ONE_ID),
                    )
                    client.execute(claimed).value() shouldBe listOf(entryOf(ONE_ID))
                    client.execute(Streams.delete(key, listOf(TWO_ID))).value() shouldBe 1L
                    val automatic = Streams.autoClaim(
                        key = key,
                        group = GROUP,
                        consumer = SECOND_CONSUMER,
                        minIdle = Duration.ZERO,
                        start = TWO_ID,
                        count = 10,
                    )
                    val result = client.execute(automatic).value()
                    result shouldBe AutoClaim(
                        next = StreamId.ZERO,
                        entries = listOf(entryOf(THREE_ID)),
                        deleted = listOf(TWO_ID),
                    )
                    val pending = client.execute(Streams.pending(key, GROUP)).value()
                    pending.consumers shouldBe mapOf(SECOND_CONSUMER to 2L)
                    pending.count shouldBe 2L
                    client.execute(Streams.acknowledge(key, GROUP, listOf(ONE_ID, THREE_ID))).value() shouldBe 2L
                    val none = client.execute(Streams.pendingEntries(key, GROUP, count = 10)).value()
                    none shouldHaveSize 0
                }
            }
        }
    }
})
