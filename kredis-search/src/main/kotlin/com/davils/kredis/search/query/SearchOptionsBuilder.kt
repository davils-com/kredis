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

package com.davils.kredis.search.query

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.SortField
import kotlin.time.Duration

/**
 * Describes the options of `FT.SEARCH`. Not thread safe; it is used once, inside the block of `Search.search`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SearchOptionsBuilder internal constructor(internal val index: String, internal val query: Query) :
    ValidatingBuilder<SearchOptions>() {
    internal val returning: MutableList<String> = mutableListOf()

    internal val parameters: MutableMap<String, Value> = linkedMapOf()

    internal var sortBy: SortField? = null

    override val subject: String get() = "search"

    /**
     * How many results are skipped, not negative; none by default.
     *
     * @since 1.0.0
     */
    public var offset: Long = 0
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most results, not negative; [DEFAULT_COUNT] by default.
     *
     * @since 1.0.0
     */
    public var count: Long = DEFAULT_COUNT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether every result carries its score; `false` by default.
     *
     * @since 1.0.0
     */
    public var isWithScores: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether every result carries its fields; `true` by default.
     *
     * @since 1.0.0
     */
    public var isWithContent: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the server searches at most, at least a millisecond; its own limit when `null`, as it is by default.
     *
     * @since 1.0.0
     */
    public var timeout: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The dialect of the query, from 1 to 4; [DEFAULT_DIALECT] by default.
     *
     * @since 1.0.0
     */
    public var dialect: Int = DEFAULT_DIALECT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Returns only these fields of every result; at most `Limits.MAX_FIELDS` in all.
     *
     * @param fields the names of the fields, each letters, digits and underscores.
     * @since 1.0.0
     */
    public fun returning(vararg fields: String) {
        checkOpen()
        returning += fields
    }

    /**
     * Sorts the results by a sortable field.
     *
     * @param field the name of the field, letters, digits and underscores.
     * @param isAscending whether the smallest value comes first.
     * @since 1.0.0
     */
    public fun sortBy(field: String, isAscending: Boolean = true) {
        checkOpen()
        sortBy = SortField(field, isAscending)
    }

    /**
     * Sets a parameter the query refers to as `$name`. A parameter is the safe way to pass input into a raw query: its
     * value travels as one argument and is never parsed as syntax.
     *
     * @param name the name, letters, digits and underscores; at most `Limits.MAX_PARAMETERS` parameters.
     * @param value the value.
     * @since 1.0.0
     */
    public fun parameter(name: String, value: Value) {
        checkOpen()
        parameters[name] = value
    }

    override fun assemble(): SearchOptions = SearchOptions(this)

    /**
     * The defaults of a search.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most results unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_COUNT: Long = 10

        /**
         * The dialect unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_DIALECT: Int = 2
    }
}
