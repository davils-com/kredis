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

package com.davils.kredis.scripting.internal

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.scripting.FunctionInfo

internal object FunctionDecoders {
    private const val LIBRARY: String = "library_name"
    private const val ENGINE: String = "engine"
    private const val FUNCTIONS: String = "functions"
    private const val NAME: String = "name"
    private const val PARTS: Int = 3

    private val fields: Decoder<Map<String, Reply>> = Decoders.map(Decoders.text, Decoders.reply)

    private val names: Decoder<List<String>> = Decoders.list(Decoder(::functionOf))

    val libraries: Decoder<List<FunctionInfo>> = Decoders.list(Decoder(::libraryOf))

    private fun libraryOf(reply: Reply): DecodeResult<FunctionInfo> = when (val decoded = fields.decode(reply)) {
        is DecodeResult.Decoded -> libraryFrom(decoded.value, reply)
        is DecodeResult.Rejected -> decoded
    }

    private fun libraryFrom(found: Map<String, Reply>, reply: Reply): DecodeResult<FunctionInfo> {
        val parts = listOf(LIBRARY, ENGINE, FUNCTIONS).mapNotNull(found::get)
        if (parts.size != PARTS) return Decoders.rejected("a function library", reply)
        return Decoders.text.decode(parts[0]).then { library ->
            Decoders.text.decode(parts[1]).then { engine ->
                names.decode(parts[2]).then { functions ->
                    Decoders.decoded(FunctionInfo(library, engine, functions))
                }
            }
        }
    }

    private fun functionOf(reply: Reply): DecodeResult<String> = when (val decoded = fields.decode(reply)) {
        is DecodeResult.Decoded -> nameOf(decoded.value, reply)
        is DecodeResult.Rejected -> decoded
    }

    private fun nameOf(found: Map<String, Reply>, reply: Reply): DecodeResult<String> {
        val name = found[NAME] ?: return Decoders.rejected("a function", reply)
        return Decoders.text.decode(name)
    }

    private inline fun <T, R> DecodeResult<T>.then(transform: (T) -> DecodeResult<R>): DecodeResult<R> = when (this) {
        is DecodeResult.Decoded -> transform(value)
        is DecodeResult.Rejected -> this
    }
}
