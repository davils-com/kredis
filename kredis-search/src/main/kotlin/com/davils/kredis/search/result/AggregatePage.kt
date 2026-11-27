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

package com.davils.kredis.search.result

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * A page of the rows of an aggregation. Its `toString` never shows a row.
 *
 * @param rows the rows, each a map of field names to values.
 * @property cursor the cursor that reads the next page, or 0 after the last page and for an aggregation without a
 *   cursor.
 * @since 1.0.0
 */
public class AggregatePage(rows: List<Map<String, String>>, public val cursor: Long) {
    /**
     * The rows, each a map of field names to values.
     *
     * @since 1.0.0
     */
    public val rows: List<Map<String, String>> = rows.immutableList()

    /**
     * Whether no page follows.
     *
     * @since 1.0.0
     */
    public val isLast: Boolean get() = cursor == 0L

    override fun equals(other: Any?): Boolean = other is AggregatePage && other.rows == rows && other.cursor == cursor

    override fun hashCode(): Int = rows.hashCode() * HASH_FACTOR + cursor.hashCode()

    override fun toString(): String = "AggregatePage(${rows.size} rows, cursor=$cursor)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
