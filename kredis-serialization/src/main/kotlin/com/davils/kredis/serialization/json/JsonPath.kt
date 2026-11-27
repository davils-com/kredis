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

package com.davils.kredis.serialization.json

import com.davils.kredis.serialization.Limits

/**
 * A JSONPath into a document, such as `$.orders[0].total`. A path travels as one argument of its command, so it can
 * never become another command; it is checked to start at the root, to fit [Limits.MAX_PATH_LENGTH] and to hold no
 * control characters.
 *
 * @property expression the path.
 * @since 1.0.0
 */
@JvmInline
public value class JsonPath private constructor(public val expression: String) {
    override fun toString(): String = expression

    /**
     * The root path and the reading of paths.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val ROOT_SIGN: String = "$"

        /**
         * The root of a document.
         *
         * @since 1.0.0
         */
        public val ROOT: JsonPath = JsonPath(ROOT_SIGN)

        /**
         * Reads [text] as a path.
         *
         * @param text the path.
         * @return the path, or `null` if it does not start with `$`, is longer than [Limits.MAX_PATH_LENGTH] or holds
         *   a control character.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): JsonPath? {
            val isShaped = text.startsWith(ROOT_SIGN) && text.length <= Limits.MAX_PATH_LENGTH
            return JsonPath(text).takeIf { isShaped && text.none(Char::isISOControl) }
        }

        /**
         * Reads [text] as a path, as [parseOrNull] does.
         *
         * @param text the path.
         * @return the path.
         * @throws IllegalArgumentException if [text] is no path; the message never repeats it.
         * @since 1.0.0
         */
        public fun parse(text: String): JsonPath =
            requireNotNull(parseOrNull(text)) { "A JSONPath starts at the root and holds no control characters" }
    }
}
