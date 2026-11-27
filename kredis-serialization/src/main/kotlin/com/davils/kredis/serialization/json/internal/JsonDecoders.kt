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

package com.davils.kredis.serialization.json.internal

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.serialization.DecodeLimits
import com.davils.kredis.serialization.internal.TextCodec
import com.davils.kredis.serialization.json.JsonType
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

internal object JsonDecoders {
    private const val MATCHES: String = "a JSON array of matches"
    private const val NUMBERS: String = "numbers per match"
    private const val TYPES: String = "JSON types per match"

    val integers: Decoder<List<Long?>> = Decoders.list(Decoders.nullable(Decoders.integer))

    val flags: Decoder<List<Boolean?>> =
        Decoders.mapped(integers) { values -> values.map { value -> value?.let { flag -> flag != 0L } } }

    val keys: Decoder<List<List<String>?>> = Decoders.list(Decoders.nullable(Decoders.list(Decoders.text)))

    val written: Decoder<Boolean> = Decoder(::writtenOf)

    val types: Decoder<List<JsonType>> = Decoder(::typesOf)

    fun numbers(limits: DecodeLimits): Decoder<List<Double?>> = Decoder { reply -> numbersOf(reply, limits) }

    fun <T> matches(format: Json, serializer: KSerializer<T>, limits: DecodeLimits): Decoder<List<T>> =
        Decoder { reply -> matchesOf(TextCodec(ListSerializer(serializer), format, limits), reply) }

    fun <T> elements(format: Json, serializer: KSerializer<T>, limits: DecodeLimits): Decoder<List<T?>> {
        val codec = TextCodec(serializer, format, limits)
        return Decoders.list(Decoders.nullable(Decoder { reply -> valueOf(codec, reply) }))
    }

    private fun <T> matchesOf(codec: TextCodec<List<T>>, reply: Reply): DecodeResult<List<T>> {
        if (reply == Reply.Nil) return Decoders.decoded(emptyList())
        return valueOf(codec, reply)
    }

    private fun <T> valueOf(codec: TextCodec<T>, reply: Reply): DecodeResult<T> {
        val bytes = Decoders.bytes.decode(reply) as? DecodeResult.Decoded ?: return Decoders.rejected(MATCHES, reply)
        return codec.decode(bytes.value)
    }

    private fun writtenOf(reply: Reply): DecodeResult<Boolean> {
        if (reply == Reply.Nil) return Decoders.decoded(false)
        return Decoders.mapped(Decoders.ok) { true }.decode(reply)
    }

    private fun numbersOf(reply: Reply, limits: DecodeLimits): DecodeResult<List<Double?>> {
        val items = Decoders.itemsOf(reply) ?: return parsedNumbers(reply, limits)
        val read = items.map(::numberOf).filterIsInstance<DecodeResult.Decoded<Double?>>()
        val numbers = read.map { number -> number.value }
        return Decoders.decoded(numbers).takeIf { numbers.size == items.size } ?: Decoders.rejected(NUMBERS, reply)
    }

    private fun parsedNumbers(reply: Reply, limits: DecodeLimits): DecodeResult<List<Double?>> {
        val codec = TextCodec(ListSerializer(Double.serializer().nullable), Json, limits)
        return valueOf(codec, reply)
    }

    private fun numberOf(reply: Reply): DecodeResult<Double?> {
        if (reply == Reply.Nil) return Decoders.decoded(null)
        val integer = (reply as? Reply.Integer)?.value
        val number = integer?.toDouble() ?: (reply as? Reply.Decimal)?.value
        return Decoders.decoded(number).takeIf { number != null } ?: Decoders.rejected(NUMBERS, reply)
    }

    private fun typesOf(reply: Reply): DecodeResult<List<JsonType>> {
        val items = Decoders.itemsOf(reply) ?: return Decoders.rejected(TYPES, reply)
        val flat = items.flatMap { item -> Decoders.itemsOf(item) ?: listOf(item) }
        val types = flat.mapNotNull(::typeOf)
        return Decoders.decoded(types).takeIf { types.size == flat.size } ?: Decoders.rejected(TYPES, reply)
    }

    private fun typeOf(reply: Reply): JsonType? {
        val text = Decoders.text.decode(reply) as? DecodeResult.Decoded
        return text?.run { JsonType.of(value) }
    }
}
