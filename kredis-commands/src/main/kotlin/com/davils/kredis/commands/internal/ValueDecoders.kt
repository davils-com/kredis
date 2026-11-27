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

package com.davils.kredis.commands.internal

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry

internal object ValueDecoders {
    val value: Decoder<Value> = Decoders.mapped(Decoders.bytes, ::Value)

    val nullableValue: Decoder<Value?> = Decoders.nullable(value)

    val values: Decoder<List<Value>> = Decoders.list(value)

    val nullableValues: Decoder<List<Value?>> = Decoders.list(nullableValue)

    val key: Decoder<Key> = Decoders.mapped(Decoders.bytes, ::Key)

    val nullableKey: Decoder<Key?> = Decoders.nullable(key)

    val keys: Decoder<List<Key>> = Decoders.list(key)

    val nullableInteger: Decoder<Long?> = Decoders.nullable(Decoders.integer)

    val integers: Decoder<List<Long>> = Decoders.list(Decoders.integer)

    val nullableIntegers: Decoder<List<Long?>> = Decoders.list(nullableInteger)

    val booleans: Decoder<List<Boolean>> = Decoders.list(Decoders.boolean)

    val nullableText: Decoder<String?> = Decoders.nullable(Decoders.text)

    val texts: Decoder<List<String>> = Decoders.list(Decoders.text)

    val nullableTexts: Decoder<List<String?>> = Decoders.list(nullableText)

    val nullableDecimal: Decoder<Double?> = Decoders.nullable(Decoders.decimal)

    val nullableDecimals: Decoder<List<Double?>> = Decoders.list(nullableDecimal)

    val valueMap: Decoder<Map<Value, Value>> = Decoders.map(value, value)

    val valuePairs: Decoder<List<Pair<Value, Value>>> = Decoder(::valuePairsOf)

    val okOrNil: Decoder<Boolean> = Decoder { reply -> Decoders.decoded(reply != Reply.Nil) }

    val valuesOrNil: Decoder<List<Value>> = Decoder(::valuesOrNilOf)

    fun partsOf(reply: Reply, size: Int): List<Reply>? {
        val items = Decoders.itemsOf(reply)
        return items?.takeIf { parts -> parts.size == size }
    }

    private fun valuesOrNilOf(reply: Reply): DecodeResult<List<Value>> {
        if (reply == Reply.Nil) return Decoders.decoded(emptyList())
        return values.decode(reply)
    }

    private fun valuePairsOf(reply: Reply): DecodeResult<List<Pair<Value, Value>>> {
        val entries = Decoders.entriesOf(reply) ?: return Decoders.rejected("pairs of fields and values", reply)
        return pairsOf(entries)
    }

    private fun pairsOf(entries: List<ReplyEntry>): DecodeResult<List<Pair<Value, Value>>> {
        val pairs = ArrayList<Pair<Value, Value>>(entries.size)
        entries.forEach { entry ->
            when (val pair = pairOf(entry)) {
                is DecodeResult.Decoded -> pairs += pair.value
                is DecodeResult.Rejected -> return pair
            }
        }
        return Decoders.decoded(pairs)
    }

    private fun pairOf(entry: ReplyEntry): DecodeResult<Pair<Value, Value>> = value.decode(entry.key).then { field ->
        value.decode(entry.value).then { found -> Decoders.decoded(field to found) }
    }
}
