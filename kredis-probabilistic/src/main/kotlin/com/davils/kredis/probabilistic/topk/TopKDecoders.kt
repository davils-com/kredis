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

package com.davils.kredis.probabilistic.topk

import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.probabilistic.internal.Reading
import com.davils.kredis.probabilistic.internal.Scalars

internal object TopKDecoders {
    private const val INFO: String = "the info of a top-k"
    private const val ITEMS: String = "items with their counts"
    private const val PAIR: Int = 2

    val info: Decoder<TopKInfo> = Decoder(::infoOf)

    val items: Decoder<List<TopKItem>> = Decoder(::itemsOf)

    private fun infoOf(reply: Reply): DecodeResult<TopKInfo> {
        val reading = Reading(reply)
        val info = TopKInfo(
            k = reading.long("k"),
            width = reading.long("width"),
            depth = reading.long("depth"),
            decay = reading.double("decay"),
        )
        return Scalars.resultOf(info.takeIf { reading.isComplete }, INFO, reply)
    }

    private fun itemsOf(reply: Reply): DecodeResult<List<TopKItem>> {
        val flat = Decoders.itemsOf(reply)?.takeIf { items -> items.size % PAIR == 0 }
        val read = flat?.chunked(PAIR) { (item, count) -> itemOf(item, count) }
        return Scalars.resultOf(read?.let(Scalars::allOf), ITEMS, reply)
    }

    private fun itemOf(item: Reply, count: Reply): TopKItem? {
        val bytes = (item as? Reply.Bulk)?.value
        val number = (count as? Reply.Integer)?.value
        if (bytes == null || number == null) return null
        return TopKItem(Value(bytes), number)
    }
}
