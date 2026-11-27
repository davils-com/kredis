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
 * The result of a search.
 *
 * @property total the number of matching documents, of which [documents] is a page.
 * @param documents the documents of the page.
 * @since 1.0.0
 */
public class SearchResult(public val total: Long, documents: List<SearchDocument>) {
    /**
     * The documents of the page.
     *
     * @since 1.0.0
     */
    public val documents: List<SearchDocument> = documents.immutableList()

    override fun equals(other: Any?): Boolean =
        other is SearchResult && other.total == total && other.documents == documents

    override fun hashCode(): Int = total.hashCode() * HASH_FACTOR + documents.hashCode()

    override fun toString(): String = "SearchResult(total=$total, ${documents.size} documents)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
