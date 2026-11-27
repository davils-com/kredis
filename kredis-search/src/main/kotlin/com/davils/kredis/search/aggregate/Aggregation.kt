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
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.Limits
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.internal.checkCount
import com.davils.kredis.search.internal.checkDialect
import com.davils.kredis.search.internal.checkDuration
import com.davils.kredis.search.internal.checkFields
import com.davils.kredis.search.internal.checkName
import com.davils.kredis.search.internal.checkParameters
import com.davils.kredis.search.internal.checkQuery
import com.davils.kredis.search.internal.checkStep
import com.davils.kredis.search.query.Query

/**
 * An aggregation as [AggregationBuilder] describes it. Its `toString` never shows the query, an expression or a
 * parameter.
 *
 * @since 1.0.0
 */
public class Aggregation internal constructor(builder: AggregationBuilder) : Validatable {
    internal val index: String = builder.index

    internal val query: Query = builder.query

    /**
     * The fields loaded into the rows.
     *
     * @since 1.0.0
     */
    public val loads: List<String> = builder.loads.immutableList()

    /**
     * The steps of the pipeline, in order.
     *
     * @since 1.0.0
     */
    public val steps: List<AggregateStep> = builder.steps.immutableList()

    /**
     * The cursor the rows are read through, or `null` to read them at once.
     *
     * @since 1.0.0
     */
    public val cursor: AggregateCursor? = builder.cursor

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
        checkFields(::loads, loads)
        checkParameters(::parameters, parameters)
        checkDialect(::dialect, dialect)
        cursor?.let { found ->
            within(::cursor) {
                checkCount(AggregateCursor::count, value = found.count, minimum = 1)
                checkDuration(AggregateCursor::maxIdle, found.maxIdle)
            }
        }
        if (steps.size > Limits.MAX_STEPS) {
            fail(::steps, "must hold at most ${Limits.MAX_STEPS} steps", ViolationCodes.TOO_MANY)
            return
        }
        each(::steps, steps) { step -> checkStep(step) }
    }

    override fun toString(): String = "Aggregation(${steps.size} steps, cursor=${cursor ?: NO_CURSOR})"

    private companion object {
        private const val NO_CURSOR: String = "none"
    }
}
