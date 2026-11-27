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

package com.davils.kredis.commands.bitmap

/**
 * A range of a bitmap from [start] to [end], both included.
 *
 * @property start the first offset; negative offsets count from the end.
 * @property end the last offset; negative offsets count from the end.
 * @property isInBits whether the offsets count bits rather than bytes.
 * @since 1.0.0
 */
public class BitRange(public val start: Long, public val end: Long, public val isInBits: Boolean = false) {
    override fun equals(other: Any?): Boolean =
        other is BitRange && other.start == start && other.end == end && other.isInBits == isInBits

    override fun hashCode(): Int = listOf(start, end, isInBits).hashCode()

    override fun toString(): String = "BitRange($start, $end, bits=$isInBits)"
}
