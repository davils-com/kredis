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

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.then
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlin.time.Duration.Companion.milliseconds

internal object StreamDecoders {
    private const val PAIR: Int = 2
    private const val TRIPLE: Int = 3
    private const val QUADRUPLE: Int = 4
    private const val THIRD: Int = 2
    private const val FOURTH: Int = 3
    private const val NAME: String = "name"
    private const val CONSUMERS: String = "consumers"
    private const val PENDING: String = "pending"
    private const val LAST_DELIVERED: String = "last-delivered-id"
    private const val NOT_AN_ID: String = "the id of a stream entry"
    private const val SEPARATOR: Char = '-'
    private const val MAX_DIGITS: Int = 20

    private val groupFields: List<String> = listOf(NAME, CONSUMERS, PENDING, LAST_DELIVERED)

    val id: Decoder<StreamId> = Decoder { reply -> Decoders.text.decode(reply).then(::idOf) }

    val nullableId: Decoder<StreamId?> = Decoders.nullable(id)

    private val ids: Decoder<List<StreamId>> = Decoders.list(id)

    private val fields: Decoder<Map<Value, Value>> =
        Decoders.mapped(Decoders.nullable(ValueDecoders.valueMap)) { found -> found.orEmpty() }

    private val entry: Decoder<StreamEntry> = Decoder(::entryOf)

    val entries: Decoder<List<StreamEntry>> = Decoders.list(entry)

    private val stream: Decoder<StreamMessages> = Decoder(::streamOf)

    private val streams: Decoder<List<StreamMessages>> = Decoders.list(stream)

    val messages: Decoder<List<StreamMessages>> = Decoder(::messagesOf)

    val summary: Decoder<PendingSummary> = Decoder(::summaryOf)

    val pending: Decoder<List<PendingEntry>> = Decoders.list(Decoder(::pendingOf))

    val autoClaim: Decoder<AutoClaim> = Decoder(::autoClaimOf)

    val groups: Decoder<List<StreamGroup>> = Decoders.list(Decoder(::groupOf))

    private val fieldMap: Decoder<Map<String, Reply>> = Decoders.map(Decoders.text, Decoders.reply)

    private val count: Decoder<Long> = Decoder(::countOf)

    private val consumer: Decoder<Pair<String, Long>> = Decoder(::consumerOf)

    private val consumers: Decoder<Map<String, Long>> =
        Decoders.mapped(Decoders.nullable(Decoders.list(consumer))) { found -> found.orEmpty().toMap() }

    private fun idOf(text: String): DecodeResult<StreamId> {
        val parts = text.split(SEPARATOR)
        val isEntryId = parts.size == PAIR && parts.all(::isNumber)
        if (!isEntryId) return DecodeResult.Rejected(NOT_AN_ID)
        return DecodeResult.Decoded(StreamId(text))
    }

    private fun isNumber(part: String): Boolean =
        part.length in 1..MAX_DIGITS && part.all { character -> character in '0'..'9' }

    private fun entryOf(reply: Reply): DecodeResult<StreamEntry> {
        val parts = ValueDecoders.partsOf(reply, PAIR) ?: return Decoders.rejected("an id and its fields", reply)
        return id.decode(parts[0]).then { decoded ->
            fields.decode(parts[1]).then { found -> Decoders.decoded(StreamEntry(decoded, found)) }
        }
    }

    private fun messagesOf(reply: Reply): DecodeResult<List<StreamMessages>> {
        if (reply == Reply.Nil) return Decoders.decoded(emptyList())
        return streams.decode(streamsOf(reply))
    }

    private fun streamsOf(reply: Reply): Reply {
        val map = reply as? Reply.Entries ?: return reply
        val pairs = map.items.map { pair -> Reply.Elements(listOf(pair.key, pair.value)) }
        return Reply.Elements(pairs)
    }

    private fun streamOf(reply: Reply): DecodeResult<StreamMessages> {
        val parts = ValueDecoders.partsOf(reply, PAIR) ?: return Decoders.rejected("a stream and its entries", reply)
        return ValueDecoders.key.decode(parts[0]).then { key ->
            entries.decode(parts[1]).then { found -> Decoders.decoded(StreamMessages(key, found)) }
        }
    }

    private fun summaryOf(reply: Reply): DecodeResult<PendingSummary> {
        val parts = ValueDecoders.partsOf(reply, QUADRUPLE) ?: return Decoders.rejected("a pending summary", reply)
        return Decoders.integer.decode(parts[0]).then { total ->
            nullableId.decode(parts[1]).then { lowest ->
                nullableId.decode(parts[THIRD]).then { highest ->
                    consumers.decode(parts[FOURTH]).then { found ->
                        val summary = PendingSummary(
                            count = total,
                            lowest = lowest,
                            highest = highest,
                            consumers = found,
                        )
                        Decoders.decoded(summary)
                    }
                }
            }
        }
    }

    private fun consumerOf(reply: Reply): DecodeResult<Pair<String, Long>> {
        val parts = ValueDecoders.partsOf(reply, PAIR) ?: return Decoders.rejected("a consumer and its count", reply)
        return Decoders.text.decode(parts[0]).then { name ->
            count.decode(parts[1]).then { total -> Decoders.decoded(name to total) }
        }
    }

    private fun countOf(reply: Reply): DecodeResult<Long> = Decoders.text.decode(reply).then { text ->
        val total = text.toLongOrNull()
        total?.let(Decoders::decoded) ?: Decoders.rejected("a count", reply)
    }

    private fun pendingOf(reply: Reply): DecodeResult<PendingEntry> {
        val parts = ValueDecoders.partsOf(reply, QUADRUPLE) ?: return Decoders.rejected("a pending entry", reply)
        return id.decode(parts[0]).then { decoded ->
            Decoders.text.decode(parts[1]).then { consumer ->
                Decoders.integer.decode(parts[THIRD]).then { idle ->
                    Decoders.integer.decode(parts[FOURTH]).then { deliveries ->
                        val entry = PendingEntry(
                            id = decoded,
                            consumer = consumer,
                            idle = idle.milliseconds,
                            deliveries = deliveries,
                        )
                        Decoders.decoded(entry)
                    }
                }
            }
        }
    }

    private fun autoClaimOf(reply: Reply): DecodeResult<AutoClaim> {
        val parts = ValueDecoders.partsOf(reply, TRIPLE) ?: return Decoders.rejected("an automatic claim", reply)
        return id.decode(parts[0]).then { next ->
            entries.decode(parts[1]).then { claimed ->
                ids.decode(parts[THIRD]).then { deleted ->
                    Decoders.decoded(AutoClaim(next = next, entries = claimed, deleted = deleted))
                }
            }
        }
    }

    private fun groupOf(reply: Reply): DecodeResult<StreamGroup> = fieldMap.decode(reply).then { found ->
        val values = groupFields.mapNotNull(found::get)
        groupFrom(values, reply)
    }

    private fun groupFrom(values: List<Reply>, reply: Reply): DecodeResult<StreamGroup> {
        if (values.size != groupFields.size) return Decoders.rejected("a stream group", reply)
        return Decoders.text.decode(values[0]).then { name ->
            Decoders.integer.decode(values[1]).then { members ->
                Decoders.integer.decode(values[THIRD]).then { waiting ->
                    id.decode(values[FOURTH]).then { last ->
                        val group = StreamGroup(
                            name = name,
                            consumers = members,
                            pending = waiting,
                            lastDelivered = last,
                        )
                        Decoders.decoded(group)
                    }
                }
            }
        }
    }
}
