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

import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString

/**
 * A key of Redis: binary-safe bytes. Its `toString` shows only its length.
 *
 * @property bytes the bytes.
 * @since 1.0.0
 */
@JvmInline
public value class Key(public val bytes: ByteString) : Comparable<Key> {
    /**
     * The bytes decoded from UTF-8; malformed bytes become the replacement character.
     *
     * @since 1.0.0
     */
    public val text: String get() = bytes.decodeToString()

    /**
     * Compares the bytes of this key with those of [other], byte by byte as unsigned numbers, so that hash maps of
     * keys stay fast even when their hashes collide.
     *
     * @param other the other key.
     * @return a negative number, zero or a positive number as this key sorts before, with or after [other].
     * @since 1.0.0
     */
    override fun compareTo(other: Key): Int = bytes.compareTo(other.bytes)

    override fun toString(): String = "Key(${bytes.size} bytes)"

    /**
     * Keys of text.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The key of [text] in UTF-8.
         *
         * @param text the text.
         * @return the key.
         * @since 1.0.0
         */
        public fun of(text: String): Key = Key(text.encodeToByteString())
    }
}
