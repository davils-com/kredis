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

package com.davils.kredis.commands.sortedset

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.then
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply

internal object ScoredDecoders {
    private const val TRIPLE: Int = 3

    private val pair: Decoder<Scored> = Decoder(::pairOf)

    private val pairs: Decoder<List<Scored>> = Decoders.list(pair)

    val scored: Decoder<List<Scored>> = Decoder(::scoredOf)

    val keyed: Decoder<KeyedScored?> = Decoders.nullable(Decoder(::keyedOf))

    private fun scoredOf(reply: Reply): DecodeResult<List<Scored>> {
        val items = Decoders.itemsOf(reply) ?: return Decoders.rejected("an array", reply)
        return itemsOf(items, reply)
    }

    private fun itemsOf(items: List<Reply>, reply: Reply): DecodeResult<List<Scored>> {
        val isNested = items.all { item -> Decoders.itemsOf(item) != null }
        if (isNested) return pairs.decode(reply)
        return flatOf(items, reply)
    }

    private fun flatOf(items: List<Reply>, reply: Reply): DecodeResult<List<Scored>> {
        if (items.size % 2 != 0) return Decoders.rejected("pairs of members and scores", reply)
        val grouped = items.chunked(2) { pair -> Reply.Elements(pair.toList()) }
        return pairs.decode(Reply.Elements(grouped))
    }

    private fun pairOf(reply: Reply): DecodeResult<Scored> {
        val items = ValueDecoders.partsOf(reply, 2) ?: return Decoders.rejected("a member and a score", reply)
        return scoredFrom(member = items[0], score = items[1])
    }

    private fun keyedOf(reply: Reply): DecodeResult<KeyedScored> {
        val items = ValueDecoders.partsOf(reply, TRIPLE)
            ?: return Decoders.rejected("a key, a member and a score", reply)
        return ValueDecoders.key.decode(items[0]).then { key ->
            scoredFrom(
                member = items[1],
                score = items[2],
            ).then { scored -> Decoders.decoded(KeyedScored(key, scored)) }
        }
    }

    private fun scoredFrom(member: Reply, score: Reply): DecodeResult<Scored> =
        ValueDecoders.value.decode(member).then { value ->
            Decoders.decimal.decode(score).then { number -> Decoders.decoded(Scored(value, number)) }
        }
}
