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

package com.davils.kredis.probabilistic.digest

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.probabilistic.internal.Reading
import com.davils.kredis.probabilistic.internal.Scalars

internal object DigestDecoders {
    private const val INFO: String = "the info of a t-digest"

    val info: Decoder<DigestInfo> = Decoder(::infoOf)

    private fun infoOf(reply: Reply): DecodeResult<DigestInfo> {
        val reading = Reading(reply)
        val info = DigestInfo(
            compression = reading.long("Compression"),
            capacity = reading.long("Capacity"),
            mergedNodes = reading.long("Merged nodes"),
            unmergedNodes = reading.long("Unmerged nodes"),
            mergedWeight = reading.double("Merged weight"),
            unmergedWeight = reading.double("Unmerged weight"),
            observations = reading.long("Observations"),
            compressions = reading.long("Total compressions"),
        )
        return Scalars.resultOf(info.takeIf { reading.isComplete }, INFO, reply)
    }
}
