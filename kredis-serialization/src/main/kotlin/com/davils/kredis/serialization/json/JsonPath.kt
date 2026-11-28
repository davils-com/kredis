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
 * [parse] reads trusted text only: a path put together from input can select other members than meant, such as every
 * member through `*` or every level through `..`. A path to a member or an element that comes from input is built with
 * [child] and [index] instead, which quote the name and write the position as a number.
 *
 * @property expression the path.
 * @since 1.0.0
 */
@JvmInline
public value class JsonPath private constructor(public val expression: String) {
    override fun toString(): String = expression

    /**
     * The member [name] of every value this path selects, written as `['name']` with every quote and backslash of
     * [name] escaped, so that a name from input selects that one member, whatever it holds: `*`, `..`, `']`, quotes
     * or backslashes.
     *
     * @param name the name of the member, which may come from input.
     * @return the path, or `null` if [name] holds a control character or the path would be longer than
     *   [Limits.MAX_PATH_LENGTH].
     * @since 1.0.0
     */
    public fun childOrNull(name: String): JsonPath? {
        val slashed = name.replace(oldValue = BACKSLASH, newValue = "$BACKSLASH$BACKSLASH")
        val escaped = slashed.replace(oldValue = QUOTE, newValue = "$BACKSLASH$QUOTE")
        return parseOrNull("$expression[$QUOTE$escaped$QUOTE]")
    }

    /**
     * The member [name] of every value this path selects, as [childOrNull] builds it.
     *
     * @param name the name of the member, which may come from input.
     * @return the path.
     * @throws IllegalArgumentException if [name] holds a control character or the path would be too long; the message
     *   never repeats [name].
     * @since 1.0.0
     */
    public fun child(name: String): JsonPath =
        requireNotNull(childOrNull(name)) { "A member name holds no control characters and fits the longest path" }

    /**
     * The element at [position] of every array this path selects, written as `[position]`; a negative position counts
     * from the end.
     *
     * @param position the position of the element, which may come from input.
     * @return the path, or `null` if the path would be longer than [Limits.MAX_PATH_LENGTH].
     * @since 1.0.0
     */
    public fun indexOrNull(position: Long): JsonPath? = parseOrNull("$expression[$position]")

    /**
     * The element at [position] of every array this path selects, as [indexOrNull] builds it.
     *
     * @param position the position of the element, which may come from input.
     * @return the path.
     * @throws IllegalArgumentException if the path would be longer than [Limits.MAX_PATH_LENGTH].
     * @since 1.0.0
     */
    public fun index(position: Long): JsonPath =
        requireNotNull(indexOrNull(position)) { "An element path fits the longest path" }

    /**
     * The root path and the reading of paths.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val ROOT_SIGN: String = "$"
        private const val BACKSLASH: String = "\\"
        private const val QUOTE: String = "'"

        /**
         * The root of a document.
         *
         * @since 1.0.0
         */
        public val ROOT: JsonPath = JsonPath(ROOT_SIGN)

        /**
         * Reads [text] as a path. The text is trusted: build a path from input with [child] and [index].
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
