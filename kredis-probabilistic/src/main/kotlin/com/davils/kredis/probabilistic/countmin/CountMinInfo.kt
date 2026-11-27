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

package com.davils.kredis.probabilistic.countmin

/**
 * What `CMS.INFO` tells about a count-min sketch.
 *
 * @property width the number of counters in a row.
 * @property depth the number of rows.
 * @property count the sum of every increment.
 * @since 1.0.0
 */
public class CountMinInfo(public val width: Long, public val depth: Long, public val count: Long) {
    private val parts: List<Long> get() = listOf(width, depth, count)

    override fun equals(other: Any?): Boolean = other is CountMinInfo && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "CountMinInfo(width=$width, depth=$depth, count=$count)"
}
