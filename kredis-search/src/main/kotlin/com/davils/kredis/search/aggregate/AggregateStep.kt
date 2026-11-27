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

package com.davils.kredis.search.aggregate

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kredis.search.SortField

/**
 * A step of the pipeline of an aggregation. Fields are named without the leading `@`, which is added when the command
 * is built.
 *
 * @since 1.0.0
 */
public sealed class AggregateStep {
    internal abstract val identity: List<Any?>

    final override fun equals(other: Any?): Boolean =
        other is AggregateStep && other.javaClass == javaClass && other.identity == identity

    final override fun hashCode(): Int = identity.hashCode()

    final override fun toString(): String = "AggregateStep.${javaClass.simpleName}"

    /**
     * Groups the rows by fields and reduces every group.
     *
     * @param fields the names of the fields; none groups every row into one.
     * @param reducers the reducers.
     * @since 1.0.0
     */
    public class GroupBy(fields: List<String>, reducers: List<Reducer>) : AggregateStep() {
        /**
         * The names of the fields.
         *
         * @since 1.0.0
         */
        public val fields: List<String> = fields.immutableList()

        /**
         * The reducers.
         *
         * @since 1.0.0
         */
        public val reducers: List<Reducer> = reducers.immutableList()

        override val identity: List<Any?> get() = listOf(fields, reducers)
    }

    /**
     * Sorts the rows.
     *
     * @param fields the fields to sort by, at least one.
     * @property max the most rows kept, or `null` for every row.
     * @since 1.0.0
     */
    public class SortBy(fields: List<SortField>, public val max: Int? = null) : AggregateStep() {
        /**
         * The fields to sort by.
         *
         * @since 1.0.0
         */
        public val fields: List<SortField> = fields.immutableList()

        override val identity: List<Any?> get() = listOf(fields, max)
    }

    /**
     * Adds a field computed by an expression.
     *
     * @property expression the expression, sent as one argument without escaping; it must never be built from input.
     * @property alias the name of the new field.
     * @since 1.0.0
     */
    public class Apply(public val expression: String, public val alias: String) : AggregateStep() {
        override val identity: List<Any?> get() = listOf(expression, alias)
    }

    /**
     * Keeps the rows an expression holds for.
     *
     * @property expression the expression, sent as one argument without escaping; it must never be built from input.
     * @since 1.0.0
     */
    public class Filter(public val expression: String) : AggregateStep() {
        override val identity: List<Any?> get() = listOf(expression)
    }

    /**
     * Keeps a slice of the rows.
     *
     * @property offset how many rows are skipped, not negative.
     * @property count how many rows are kept, not negative.
     * @since 1.0.0
     */
    public class Limit(public val offset: Long, public val count: Long) : AggregateStep() {
        override val identity: List<Any?> get() = listOf(offset, count)
    }
}
