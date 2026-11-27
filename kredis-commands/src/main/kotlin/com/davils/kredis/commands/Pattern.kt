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

package com.davils.kredis.commands

import com.davils.kredis.core.command.Key
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.buildByteString
import kotlinx.io.bytestring.encodeToByteString

/**
 * A glob pattern of Redis, as `KEYS`, `SCAN … MATCH` and `CONFIG GET` read it. A pattern travels as one argument.
 * Build a pattern from input only through [literal] or [prefix], which escape every character a glob gives a
 * meaning, so that input never widens what the pattern matches; [glob] takes the text as it is and is meant for
 * patterns the application writes itself. Its `toString` shows only its length.
 *
 * @property bytes the bytes of the pattern as the server reads it.
 * @since 1.0.0
 */
public class Pattern private constructor(public val bytes: ByteString) {
    override fun equals(other: Any?): Boolean = other is Pattern && other.bytes == bytes

    override fun hashCode(): Int = bytes.hashCode()

    override fun toString(): String = "Pattern(${bytes.size} bytes)"

    /**
     * The ways to build a pattern.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val ESCAPE: Byte = '\\'.code.toByte()
        private const val ANY: Byte = '*'.code.toByte()

        private const val ONE: Byte = '?'.code.toByte()
        private const val OPEN: Byte = '['.code.toByte()
        private const val CLOSE: Byte = ']'.code.toByte()

        private val special: Set<Byte> = setOf(ESCAPE, ANY, ONE, OPEN, CLOSE)

        /**
         * Matches everything.
         *
         * @since 1.0.0
         */
        public val ALL: Pattern = Pattern(ByteString(ANY))

        /**
         * The glob [text] as it is: `*`, `?`, `[…]` and `\` keep their meaning. Never build it from input.
         *
         * @param text the glob.
         * @return the pattern.
         * @since 1.0.0
         */
        public fun glob(text: String): Pattern = Pattern(text.encodeToByteString())

        /**
         * Matches exactly [text], every special character of a glob escaped.
         *
         * @param text the text.
         * @return the pattern.
         * @since 1.0.0
         */
        public fun literal(text: String): Pattern = Pattern(escaped(text.encodeToByteString()))

        /**
         * Matches exactly [key], every special character of a glob escaped.
         *
         * @param key the key.
         * @return the pattern.
         * @since 1.0.0
         */
        public fun literal(key: Key): Pattern = Pattern(escaped(key.bytes))

        /**
         * Matches everything that starts with [text], every special character of a glob in it escaped.
         *
         * @param text the prefix.
         * @return the pattern.
         * @since 1.0.0
         */
        public fun prefix(text: String): Pattern = prefixed(text.encodeToByteString())

        /**
         * Matches every key that starts with the bytes of [key], every special character of a glob in it escaped.
         *
         * @param key the prefix.
         * @return the pattern.
         * @since 1.0.0
         */
        public fun prefix(key: Key): Pattern = prefixed(key.bytes)

        private fun prefixed(bytes: ByteString): Pattern = Pattern(escaped(bytes, ANY))

        private fun escaped(bytes: ByteString, vararg tail: Byte): ByteString = buildByteString(bytes.size + 1) {
            for (index in 0 until bytes.size) {
                val byte = bytes[index]
                if (byte in special) append(ESCAPE)
                append(byte)
            }
            tail.forEach { byte -> append(byte) }
        }
    }
}
