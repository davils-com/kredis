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
import com.davils.kore.core.collection.immutableMap

/**
 * A document a search found. Its `toString` never shows the id or a field.
 *
 * @property id the key of the document.
 * @property score the score, or `null` unless the search asked for scores.
 * @param fields the fields, empty unless the search asked for content.
 * @since 1.0.0
 */
public class SearchDocument(public val id: String, public val score: Double?, fields: Map<String, String>) {
    /**
     * The fields, empty unless the search asked for content.
     *
     * @since 1.0.0
     */
    public val fields: Map<String, String> = fields.immutableMap()

    private val identity: List<Any?> get() = listOf(id, score, fields)

    override fun equals(other: Any?): Boolean = other is SearchDocument && other.identity == identity

    override fun hashCode(): Int = identity.hashCode()

    override fun toString(): String = "SearchDocument(${fields.size} fields)"
}
