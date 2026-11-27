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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.SortField
import com.davils.kredis.search.query.Query
import com.davils.kredis.search.query.SearchOptionsBuilder
import kotlin.time.Duration

/**
 * Describes the pipeline of `FT.AGGREGATE`. Fields are named without the leading `@`, which is added when the command
 * is built. Not thread safe; it is used once, inside the block of `Search.aggregate` or `aggregatePages`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AggregationBuilder internal constructor(internal val index: String, internal val query: Query) :
    ValidatingBuilder<Aggregation>() {
    internal val loads: MutableList<String> = mutableListOf()

    internal val steps: MutableList<AggregateStep> = mutableListOf()

    internal val parameters: MutableMap<String, Value> = linkedMapOf()

    internal var cursor: AggregateCursor? = null

    override val subject: String get() = "aggregation"

    /**
     * The dialect of the query, from 1 to 4; `SearchOptionsBuilder.DEFAULT_DIALECT` by default.
     *
     * @since 1.0.0
     */
    public var dialect: Int = SearchOptionsBuilder.DEFAULT_DIALECT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Loads fields of the documents into the rows; at most `Limits.MAX_FIELDS` in all.
     *
     * @param fields the names of the fields, letters, digits and underscores.
     * @since 1.0.0
     */
    public fun load(vararg fields: String) {
        checkOpen()
        loads += fields
    }

    /**
     * Groups the rows by fields and reduces every group; at most `Limits.MAX_STEPS` steps and reducers.
     *
     * @param fields the names of the fields; none groups every row into one.
     * @param reducers the reducers.
     * @since 1.0.0
     */
    public fun groupBy(vararg fields: String, reducers: List<Reducer>) {
        checkOpen()
        steps += AggregateStep.GroupBy(fields.toList(), reducers)
    }

    /**
     * Sorts the rows.
     *
     * @param fields the fields to sort by, at least one.
     * @param max the most rows kept, at least 1, or `null` for every row.
     * @since 1.0.0
     */
    public fun sortBy(vararg fields: SortField, max: Int? = null) {
        checkOpen()
        steps += AggregateStep.SortBy(fields.toList(), max)
    }

    /**
     * Adds a field computed by an expression. The expression is sent as one argument without escaping, so it must
     * never be built from input.
     *
     * @param expression the expression, at most `Limits.MAX_EXPRESSION_LENGTH` characters.
     * @param alias the name of the new field, letters, digits and underscores.
     * @since 1.0.0
     */
    public fun apply(expression: String, alias: String) {
        checkOpen()
        steps += AggregateStep.Apply(expression, alias)
    }

    /**
     * Keeps the rows an expression holds for. The expression is sent as one argument without escaping, so it must
     * never be built from input.
     *
     * @param expression the expression, at most `Limits.MAX_EXPRESSION_LENGTH` characters.
     * @since 1.0.0
     */
    public fun filter(expression: String) {
        checkOpen()
        steps += AggregateStep.Filter(expression)
    }

    /**
     * Keeps a slice of the rows.
     *
     * @param offset how many rows are skipped, not negative.
     * @param count how many rows are kept, not negative.
     * @since 1.0.0
     */
    public fun limit(offset: Long, count: Long) {
        checkOpen()
        steps += AggregateStep.Limit(offset, count)
    }

    /**
     * Sets a parameter the query refers to as `$name`; its value travels as one argument and is never parsed as
     * syntax.
     *
     * @param name the name, letters, digits and underscores; at most `Limits.MAX_PARAMETERS` parameters.
     * @param value the value.
     * @since 1.0.0
     */
    public fun parameter(name: String, value: Value) {
        checkOpen()
        parameters[name] = value
    }

    /**
     * Reads the rows in pages through a cursor.
     *
     * @param count the most rows of a page, at least 1.
     * @param maxIdle how long the server keeps an unread cursor, at least a millisecond, or `null` for its default.
     * @since 1.0.0
     */
    public fun cursor(count: Long, maxIdle: Duration? = null) {
        checkOpen()
        cursor = AggregateCursor(count, maxIdle)
    }

    override fun assemble(): Aggregation = Aggregation(this)
}
