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

package com.davils.kredis.probabilistic.cuckoo

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.probabilistic.internal.Reading
import com.davils.kredis.probabilistic.internal.Scalars

internal object CuckooDecoders {
    private const val INFO: String = "the info of a cuckoo filter"
    private const val INSERTIONS: String = "insertions"

    val info: Decoder<CuckooInfo> = Decoder(::infoOf)

    val insertions: Decoder<List<CuckooInsertion>> = Decoder(::insertionsOf)

    private fun infoOf(reply: Reply): DecodeResult<CuckooInfo> {
        val reading = Reading(reply)
        val info = CuckooInfo(
            size = reading.long("Size"),
            buckets = reading.long("Number of buckets"),
            filters = reading.long("Number of filters"),
            items = reading.long("Number of items inserted"),
            deleted = reading.long("Number of items deleted"),
            bucketSize = reading.long("Bucket size"),
            expansion = reading.long("Expansion rate"),
            maxIterations = reading.long("Max iterations"),
        )
        return Scalars.resultOf(info.takeIf { reading.isComplete }, INFO, reply)
    }

    private fun insertionsOf(reply: Reply): DecodeResult<List<CuckooInsertion>> {
        val items = Decoders.itemsOf(reply)
        val read = items?.map(::insertionOf)
        return Scalars.resultOf(read?.let(Scalars::allOf), INSERTIONS, reply)
    }

    private fun insertionOf(reply: Reply): CuckooInsertion? {
        val code = (reply as? Reply.Integer)?.value ?: return null
        return CuckooInsertion.of(code)
    }
}
