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

package com.davils.kredis.commands.geo

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.then
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply

internal object GeoDecoders {
    private const val DETAILS: Int = 3
    private const val THIRD: Int = 2

    private val position: Decoder<GeoPosition> = Decoder(::positionOf)

    val positions: Decoder<List<GeoPosition?>> = Decoders.list(Decoders.nullable(position))

    val matches: Decoder<List<GeoMatch>> = Decoders.list(Decoder(::matchOf))

    private fun positionOf(reply: Reply): DecodeResult<GeoPosition> {
        val parts = ValueDecoders.partsOf(reply, 2) ?: return Decoders.rejected("a longitude and a latitude", reply)
        return Decoders.decimal.decode(parts[0]).then { longitude ->
            Decoders.decimal.decode(parts[1]).then { latitude -> Decoders.decoded(GeoPosition(longitude, latitude)) }
        }
    }

    private fun matchOf(reply: Reply): DecodeResult<GeoMatch> {
        val parts = ValueDecoders.partsOf(reply, DETAILS)
            ?: return Decoders.rejected("a member, its distance and its position", reply)
        return ValueDecoders.value.decode(parts[0]).then { value ->
            Decoders.decimal.decode(parts[1]).then { distance ->
                position.decode(parts[THIRD]).then { found -> Decoders.decoded(GeoMatch(value, distance, found)) }
            }
        }
    }
}
