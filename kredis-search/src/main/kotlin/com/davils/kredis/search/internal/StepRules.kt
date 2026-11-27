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

package com.davils.kredis.search.internal

import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.search.Limits
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.aggregate.AggregateStep
import com.davils.kredis.search.aggregate.Reducer

private val FRACTION: ClosedFloatingPointRange<Double> = 0.0..1.0

internal fun ValidationScope.checkStep(step: AggregateStep): Unit = when (step) {
    is AggregateStep.GroupBy -> {
        groupBy(step)
    }

    is AggregateStep.SortBy -> {
        sortBy(step)
    }

    is AggregateStep.Apply -> {
        checkExpression(AggregateStep.Apply::expression, step.expression)
        checkField(AggregateStep.Apply::alias, step.alias)
    }

    is AggregateStep.Filter -> {
        checkExpression(AggregateStep.Filter::expression, step.expression)
    }

    is AggregateStep.Limit -> {
        checkCount(AggregateStep.Limit::offset, value = step.offset, minimum = 0)
        checkCount(AggregateStep.Limit::count, value = step.count, minimum = 0)
    }
}

private fun ValidationScope.groupBy(step: AggregateStep.GroupBy) {
    checkFields(AggregateStep.GroupBy::fields, step.fields)
    if (step.reducers.size > Limits.MAX_STEPS) {
        fail(AggregateStep.GroupBy::reducers, "must hold at most ${Limits.MAX_STEPS} reducers", ViolationCodes.TOO_MANY)
        return
    }
    each(AggregateStep.GroupBy::reducers, step.reducers) { reducer -> checkReducer(reducer) }
}

private fun ValidationScope.sortBy(step: AggregateStep.SortBy) {
    checkSortFields(AggregateStep.SortBy::fields, step.fields)
    val max = step.max ?: return
    checkCount(AggregateStep.SortBy::max, value = max.toLong(), minimum = 1)
}

private fun ValidationScope.checkReducer(reducer: Reducer) {
    reducer.field?.let { field -> checkField(Reducer::field, field) }
    reducer.alias?.let { alias -> checkField(Reducer::alias, alias) }
    if (reducer.extra.all { value -> value in FRACTION }) return
    fail(Reducer::extra, "must be a fraction between 0 and 1", ViolationCodes.INVALID_NUMBER)
}
