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

package com.davils.kredis.commands.server

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.then
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlin.time.Instant

internal object ServerDecoders {
    private const val NANOS_PER_MICRO: Long = 1_000
    private val micros: LongRange = 0L..999_999L

    val time: Decoder<Instant> = Decoder(::timeOf)

    val seconds: Decoder<Instant> = Decoders.mapped(Decoders.integer, Instant::fromEpochSeconds)

    val textMap: Decoder<Map<String, String>> = Decoders.map(Decoders.text, Decoders.text)

    val acknowledgement: Decoder<AppendOnlyAcknowledgement> = Decoder(::acknowledgementOf)

    private val number: Decoder<Long> = Decoder(::numberOf)

    private fun timeOf(reply: Reply): DecodeResult<Instant> {
        val parts = ValueDecoders.partsOf(reply, 2) ?: return Decoders.rejected("seconds and microseconds", reply)
        return number.decode(parts[0]).then { seconds ->
            number.decode(parts[1]).then { fraction -> instantOf(seconds, fraction, parts[1]) }
        }
    }

    private fun instantOf(seconds: Long, fraction: Long, reply: Reply): DecodeResult<Instant> {
        if (fraction !in micros) return Decoders.rejected("microseconds below one second", reply)
        return Decoders.decoded(
            Instant.fromEpochSeconds(epochSeconds = seconds, nanosecondAdjustment = fraction * NANOS_PER_MICRO),
        )
    }

    private fun numberOf(reply: Reply): DecodeResult<Long> = Decoders.text.decode(reply).then { text ->
        val value = text.toLongOrNull()
        value?.let(Decoders::decoded) ?: Decoders.rejected("a number", reply)
    }

    private fun acknowledgementOf(reply: Reply): DecodeResult<AppendOnlyAcknowledgement> {
        val parts = ValueDecoders.partsOf(reply, 2) ?: return Decoders.rejected("two counts", reply)
        return Decoders.integer.decode(parts[0]).then { local ->
            Decoders.integer.decode(parts[1]).then { replicas ->
                Decoders.decoded(AppendOnlyAcknowledgement(local = local, replicas = replicas))
            }
        }
    }
}
