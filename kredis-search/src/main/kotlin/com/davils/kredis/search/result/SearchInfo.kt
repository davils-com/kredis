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
import com.davils.kore.core.text.SafeText

/**
 * What `FT.INFO` tells about an index. Its `toString` escapes the name, which the server answers, through `SafeText`.
 *
 * @property name the name of the index.
 * @property documents the number of indexed documents.
 * @property isIndexing whether the index is still indexing existing documents.
 * @since 1.0.0
 */
public class SearchInfo(public val name: String, public val documents: Long, public val isIndexing: Boolean) {
    private val identity: List<Any> get() = listOf(name, documents, isIndexing)

    override fun equals(other: Any?): Boolean = other is SearchInfo && other.identity == identity

    override fun hashCode(): Int = identity.hashCode()

    override fun toString(): String =
        "SearchInfo(name=${SafeText.text(name)}, documents=$documents, isIndexing=$isIndexing)"
}
