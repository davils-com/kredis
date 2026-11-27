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

package com.davils.kredis.search.query

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.SortField
import com.davils.kredis.search.internal.checkCount
import com.davils.kredis.search.internal.checkDialect
import com.davils.kredis.search.internal.checkDuration
import com.davils.kredis.search.internal.checkField
import com.davils.kredis.search.internal.checkFields
import com.davils.kredis.search.internal.checkName
import com.davils.kredis.search.internal.checkParameters
import com.davils.kredis.search.internal.checkQuery
import kotlin.time.Duration

/**
 * A search as [SearchOptionsBuilder] describes it. Its `toString` never shows the query or a parameter.
 *
 * @since 1.0.0
 */
public class SearchOptions internal constructor(builder: SearchOptionsBuilder) : Validatable {
    internal val index: String = builder.index

    internal val query: Query = builder.query

    /**
     * How many results are skipped.
     *
     * @since 1.0.0
     */
    public val offset: Long = builder.offset

    /**
     * The most results.
     *
     * @since 1.0.0
     */
    public val count: Long = builder.count

    /**
     * The only fields every result carries, or none for every field.
     *
     * @since 1.0.0
     */
    public val returning: List<String> = builder.returning.immutableList()

    /**
     * The field the results are sorted by, or `null`.
     *
     * @since 1.0.0
     */
    public val sortBy: SortField? = builder.sortBy

    /**
     * Whether every result carries its score.
     *
     * @since 1.0.0
     */
    public val isWithScores: Boolean = builder.isWithScores

    /**
     * Whether every result carries its fields.
     *
     * @since 1.0.0
     */
    public val isWithContent: Boolean = builder.isWithContent

    /**
     * How long the server searches at most, or `null`.
     *
     * @since 1.0.0
     */
    public val timeout: Duration? = builder.timeout

    /**
     * The parameters of the query.
     *
     * @since 1.0.0
     */
    public val parameters: Map<String, Value> = builder.parameters.immutableMap()

    /**
     * The dialect of the query.
     *
     * @since 1.0.0
     */
    public val dialect: Int = builder.dialect

    override fun ValidationScope.validate() {
        checkName(::index, index)
        checkQuery(::query, query)
        checkCount(::offset, value = offset, minimum = 0)
        checkCount(::count, value = count, minimum = 0)
        checkFields(::returning, returning)
        sortBy?.let { sort -> checkField(::sortBy, sort.name) }
        checkDuration(::timeout, timeout)
        checkParameters(::parameters, parameters)
        checkDialect(::dialect, dialect)
    }

    override fun toString(): String = "SearchOptions(offset=$offset, count=$count, dialect=$dialect)"
}
