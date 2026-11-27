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

package com.davils.kredis.patterns.internal

import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration

internal object Lua {
    private const val LINE: String = "\n"

    fun source(vararg lines: String): String = lines.joinToString(separator = LINE)

    fun <T> sized(element: Decoder<T>, size: Int): Decoder<List<T>> {
        val list = Decoders.list(element)
        return Decoder { reply ->
            val decoded = list.decode(reply)
            val isSized = decoded is DecodeResult.Decoded && decoded.value.size == size
            decoded.takeIf { isSized } ?: Decoders.rejected("$size items", reply)
        }
    }

    fun millis(duration: Duration): Value = number(duration.inWholeMilliseconds)

    fun micros(duration: Duration): Value = number(duration.inWholeMicroseconds)

    fun number(value: Long): Value = Value.of(value.toString())
}
