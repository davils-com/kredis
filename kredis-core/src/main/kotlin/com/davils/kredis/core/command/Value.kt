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

package com.davils.kredis.core.command

import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.reply.DecodeResult
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

/**
 * A value of an argument: binary-safe bytes. Its `toString` shows only its length.
 *
 * @property bytes the bytes.
 * @since 1.0.0
 */
@JvmInline
public value class Value(public val bytes: ByteString) : Comparable<Value> {
    /**
     * Decodes the value through [codec].
     *
     * @param T the type of the value.
     * @param codec the codec.
     * @return the decoded value, or why the bytes hold none.
     * @since 1.0.0
     */
    public fun <T> decode(codec: Codec<T>): DecodeResult<T> = codec.decode(bytes)

    /**
     * Compares the bytes of this value with those of [other], byte by byte as unsigned numbers, so that hash maps of
     * values stay fast even when their hashes collide.
     *
     * @param other the other value.
     * @return a negative number, zero or a positive number as this value sorts before, with or after [other].
     * @since 1.0.0
     */
    override fun compareTo(other: Value): Int = bytes.compareTo(other.bytes)

    override fun toString(): String = "Value(${bytes.size} bytes)"

    /**
     * Values of text and of codecs.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The value of [text] in UTF-8.
         *
         * @param text the text.
         * @return the value.
         * @since 1.0.0
         */
        public fun of(text: String): Value = Value(text.encodeToByteString())

        /**
         * The value of [value] as [codec] encodes it.
         *
         * @param T the type of the value.
         * @param value the value.
         * @param codec the codec.
         * @return the value.
         * @since 1.0.0
         */
        public fun <T> of(value: T, codec: Codec<T>): Value = Value(codec.encode(value))
    }
}
