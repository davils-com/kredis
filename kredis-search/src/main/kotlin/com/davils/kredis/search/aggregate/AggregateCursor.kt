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

package com.davils.kredis.search.aggregate

import kotlin.time.Duration

/**
 * Reads an aggregation in pages through a cursor.
 *
 * @property count the most rows of a page, at least 1.
 * @property maxIdle how long the server keeps an unread cursor, at least a millisecond, or `null` for its default.
 * @since 1.0.0
 */
public class AggregateCursor(public val count: Long, public val maxIdle: Duration? = null) {
    override fun equals(other: Any?): Boolean =
        other is AggregateCursor && other.count == count && other.maxIdle == maxIdle

    override fun hashCode(): Int = count.hashCode() * HASH_FACTOR + maxIdle.hashCode()

    override fun toString(): String = "AggregateCursor(count=$count, maxIdle=${maxIdle ?: NONE})"

    private companion object {
        private const val HASH_FACTOR: Int = 31
        private const val NONE: String = "none"
    }
}
