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

package com.davils.kredis.probabilistic.bloom

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.probabilistic.internal.Reading
import com.davils.kredis.probabilistic.internal.Scalars

internal object BloomDecoders {
    private const val INFO: String = "the info of a Bloom filter"

    val info: Decoder<BloomInfo> = Decoder(::infoOf)

    private fun infoOf(reply: Reply): DecodeResult<BloomInfo> {
        val reading = Reading(reply)
        val info = BloomInfo(
            capacity = reading.long("Capacity"),
            size = reading.long("Size"),
            filters = reading.long("Number of filters"),
            items = reading.long("Number of items inserted"),
            expansion = reading.optionalLong("Expansion rate"),
        )
        return Scalars.resultOf(info.takeIf { reading.isComplete }, INFO, reply)
    }
}
