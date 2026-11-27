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

package com.davils.kredis.search.index

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes an index for `FT.CREATE`. Not thread safe; it is used once, inside the block of `Search.create`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SearchIndexBuilder internal constructor(internal val name: String) : ValidatingBuilder<SearchIndex>() {
    internal val prefixes: MutableList<String> = mutableListOf()

    internal val fields: MutableList<SearchField> = mutableListOf()

    override val subject: String get() = "search index"

    /**
     * What the index reads its documents from; [SearchTarget.Hash] by default.
     *
     * @since 1.0.0
     */
    public var target: SearchTarget = SearchTarget.Hash
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * An expression a document must satisfy to be indexed, in the syntax of the aggregations, or `null`, as it is by
     * default. It is sent as one argument without escaping, so it must never be built from input.
     *
     * @since 1.0.0
     */
    public var filter: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The language of stemming, such as `german`, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public var language: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Indexes only the keys that start with [prefix]; at most `Limits.MAX_PREFIXES`, none blank.
     *
     * @param prefix the prefix.
     * @since 1.0.0
     */
    public fun prefix(prefix: String) {
        checkOpen()
        prefixes += prefix
    }

    /**
     * Adds a field to the schema; at least one and at most `Limits.MAX_FIELDS`.
     *
     * @param field the field.
     * @since 1.0.0
     */
    public fun field(field: SearchField) {
        checkOpen()
        fields += field
    }

    override fun assemble(): SearchIndex = SearchIndex(this)
}
