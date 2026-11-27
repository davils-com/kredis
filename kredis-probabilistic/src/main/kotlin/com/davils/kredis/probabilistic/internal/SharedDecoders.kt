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

package com.davils.kredis.probabilistic.internal

import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.probabilistic.FilterChunk
import kotlinx.io.bytestring.ByteString

internal object SharedDecoders {
    private const val CHUNK: String = "an iterator and a chunk"
    private const val PARTS: Int = 2

    val booleans: Decoder<List<Boolean>> = Decoders.list(Decoders.boolean)

    val integers: Decoder<List<Long>> = Decoders.list(Decoders.integer)

    val decimals: Decoder<List<Double>> = Decoders.list(Decoders.decimal)

    val value: Decoder<Value> = Decoders.mapped(Decoders.bytes, ::Value)

    val nullableValues: Decoder<List<Value?>> = Decoders.list(Decoders.nullable(value))

    val chunk: Decoder<FilterChunk> = Decoder(::chunkOf)

    private fun chunkOf(reply: Reply): DecodeResult<FilterChunk> {
        val items = Decoders.itemsOf(reply).orEmpty()
        val parts = items.takeIf { found -> found.size == PARTS }.orEmpty()
        val iterator = (parts.firstOrNull() as? Reply.Integer)?.value
        val data = parts.lastOrNull()?.let(::dataOf)
        return Scalars.resultOf(assembled(iterator, data), CHUNK, reply)
    }

    private fun assembled(iterator: Long?, data: ByteString?): FilterChunk? {
        if (iterator == null || data == null) return null
        return FilterChunk(iterator, data)
    }

    private fun dataOf(reply: Reply): ByteString? {
        if (reply == Reply.Nil) return ByteString()
        return (reply as? Reply.Bulk)?.value
    }
}
