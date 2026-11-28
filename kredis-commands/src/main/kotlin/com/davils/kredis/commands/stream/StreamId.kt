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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.commands.stream

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * The id of an entry of a stream, such as `1700000000000-0`, or one of the special ids a command reads. It travels
 * as one argument; the server refuses text that is no id. An id the server answers is read only in the form
 * `milliseconds-sequence` of decimal digits; any other answer is a decode failure. Its `toString` escapes the text
 * through `SafeText`, so an id a caller built from input can neither forge a line nor control a terminal.
 *
 * @property text the id as Redis writes it.
 * @since 1.0.0
 */
@JvmInline
public value class StreamId(public val text: String) {
    override fun toString(): String = SafeText.text(text)

    /**
     * The special ids.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * `*`: lets `XADD` choose the id.
         *
         * @since 1.0.0
         */
        public val AUTO: StreamId = StreamId("*")

        /**
         * `-`: the lowest id, for ranges.
         *
         * @since 1.0.0
         */
        public val MIN: StreamId = StreamId("-")

        /**
         * `+`: the highest id, for ranges.
         *
         * @since 1.0.0
         */
        public val MAX: StreamId = StreamId("+")

        /**
         * `$`: the last entry of the stream, for groups and for reading only what comes next.
         *
         * @since 1.0.0
         */
        public val LATEST: StreamId = StreamId("$")

        /**
         * `>`: the entries no consumer of the group was given yet, for `XREADGROUP`.
         *
         * @since 1.0.0
         */
        public val UNDELIVERED: StreamId = StreamId(">")

        /**
         * `0-0`: before the first entry.
         *
         * @since 1.0.0
         */
        public val ZERO: StreamId = StreamId("0-0")
    }
}
