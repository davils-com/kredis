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

package com.davils.kredis.core.codec

import com.davils.kredis.core.reply.DecodeResult
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString

/**
 * The codecs of the plain types.
 *
 * @since 1.0.0
 */
public object Codecs {
    private const val TRUE: String = "1"
    private const val FALSE: String = "0"
    private val booleans: Map<String, Boolean> = mapOf(TRUE to true, FALSE to false)

    /**
     * Text as UTF-8; malformed bytes become the replacement character.
     *
     * @since 1.0.0
     */
    public val utf8: Codec<String> = codec(encoder = String::encodeToByteString) { bytes ->
        DecodeResult.Decoded(bytes.decodeToString())
    }

    /**
     * Bytes as they are.
     *
     * @since 1.0.0
     */
    public val bytes: Codec<ByteString> = codec(encoder = { value -> value }) { bytes -> DecodeResult.Decoded(bytes) }

    /**
     * A signed 64-bit integer in decimal digits, as `INCR` reads it.
     *
     * @since 1.0.0
     */
    public val long: Codec<Long> = codec(encoder = { value -> value.toString().encodeToByteString() }) { bytes ->
        parsed(bytes, "an integer") { text -> text.toLongOrNull() }
    }

    /**
     * A double as `INCRBYFLOAT` reads it, `inf` and `-inf` included; NaN cannot be stored.
     *
     * @since 1.0.0
     */
    public val double: Codec<Double> = codec(encoder = { value -> Numbers.text(value).encodeToByteString() }) { bytes ->
        parsed(bytes, "a double", Numbers::parse)
    }

    /**
     * A boolean as `1` and `0`.
     *
     * @since 1.0.0
     */
    public val boolean: Codec<Boolean> = codec(encoder = ::flagOf) { bytes ->
        parsed(bytes, "a boolean") { text -> booleans[text] }
    }

    /**
     * A codec of two functions.
     *
     * @param T the type of the values.
     * @param encoder turns a value into bytes.
     * @param decoder turns bytes into a value.
     * @return the codec.
     * @since 1.0.0
     */
    public fun <T> codec(encoder: (T) -> ByteString, decoder: (ByteString) -> DecodeResult<T>): Codec<T> =
        object : Codec<T> {
            override fun encode(value: T): ByteString = encoder(value)

            override fun decode(bytes: ByteString): DecodeResult<T> = decoder(bytes)
        }

    private fun flagOf(value: Boolean): ByteString {
        if (value) return TRUE.encodeToByteString()
        return FALSE.encodeToByteString()
    }

    private fun <T : Any> parsed(bytes: ByteString, expected: String, parse: (String) -> T?): DecodeResult<T> {
        val value = parse(bytes.decodeToString())
        if (value == null) return DecodeResult.Rejected("expected $expected in ${bytes.size} bytes")
        return DecodeResult.Decoded(value)
    }
}
