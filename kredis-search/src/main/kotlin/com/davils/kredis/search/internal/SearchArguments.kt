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

import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.SortField
import com.davils.kredis.search.aggregate.AggregateCursor
import com.davils.kredis.search.aggregate.AggregateStep
import com.davils.kredis.search.aggregate.Aggregation
import com.davils.kredis.search.aggregate.Reducer
import com.davils.kredis.search.index.SearchIndex
import com.davils.kredis.search.query.SearchOptions

internal object SearchArguments {
    private const val PAIR: Int = 2
    private const val PROPERTY: String = "@"

    fun CommandBuilder.schema(index: SearchIndex) {
        token(index.name)
        token("ON")
        token(index.target.token)
        counted("PREFIX", index.prefixes)
        index.filter?.let { filter -> tokens("FILTER", filter) }
        index.language?.let { language -> tokens("LANGUAGE", language) }
        token("SCHEMA")
        index.fields.forEach { field -> FieldArguments.of(field).forEach(::token) }
    }

    fun CommandBuilder.searching(options: SearchOptions) {
        token(options.index)
        token(QueryText.render(options.query))
        if (!options.isWithContent) token("NOCONTENT")
        if (options.isWithScores) token("WITHSCORES")
        counted("RETURN", options.returning)
        options.sortBy?.let { sort -> tokens("SORTBY", sort.name, directionOf(sort)) }
        options.timeout?.let { timeout -> option("TIMEOUT", timeout.inWholeMilliseconds) }
        token("LIMIT")
        number(options.offset)
        number(options.count)
        parameters(options.parameters)
        option("DIALECT", options.dialect.toLong())
    }

    fun CommandBuilder.aggregating(aggregation: Aggregation) {
        token(aggregation.index)
        token(QueryText.render(aggregation.query))
        counted("LOAD", aggregation.loads.map(::property))
        aggregation.steps.forEach { step -> pipelineStep(step) }
        aggregation.cursor?.let { cursor -> withCursor(cursor) }
        parameters(aggregation.parameters)
        option("DIALECT", aggregation.dialect.toLong())
    }

    private fun CommandBuilder.withCursor(cursor: AggregateCursor) {
        token("WITHCURSOR")
        option("COUNT", cursor.count)
        cursor.maxIdle?.let { idle -> option("MAXIDLE", idle.inWholeMilliseconds) }
    }

    private fun CommandBuilder.pipelineStep(step: AggregateStep) {
        when (step) {
            is AggregateStep.GroupBy -> {
                groupBy(step)
            }

            is AggregateStep.SortBy -> {
                sortBy(step)
            }

            is AggregateStep.Apply -> {
                tokens("APPLY", step.expression, "AS", step.alias)
            }

            is AggregateStep.Filter -> {
                tokens("FILTER", step.expression)
            }

            is AggregateStep.Limit -> {
                token("LIMIT")
                number(step.offset)
                number(step.count)
            }
        }
    }

    private fun CommandBuilder.groupBy(step: AggregateStep.GroupBy) {
        token("GROUPBY")
        number(step.fields.size.toLong())
        step.fields.forEach { field -> token(property(field)) }
        step.reducers.forEach { reducer -> reduce(reducer) }
    }

    private fun CommandBuilder.reduce(reducer: Reducer) {
        token("REDUCE")
        token(reducer.function)
        val field = reducer.field?.let(::property)
        number(listOfNotNull(field).size.toLong() + reducer.extra.size)
        field?.let(::token)
        reducer.extra.forEach(::number)
        reducer.alias?.let { alias -> tokens("AS", alias) }
    }

    private fun CommandBuilder.sortBy(step: AggregateStep.SortBy) {
        token("SORTBY")
        number((step.fields.size * PAIR).toLong())
        step.fields.forEach { field -> tokens(property(field.name), directionOf(field)) }
        step.max?.let { max -> option("MAX", max.toLong()) }
    }

    private fun CommandBuilder.parameters(parameters: Map<String, Value>) {
        if (parameters.isEmpty()) return
        token("PARAMS")
        number((parameters.size * PAIR).toLong())
        parameters.forEach { (name, value) ->
            token(name)
            value(value)
        }
    }

    private fun CommandBuilder.counted(keyword: String, words: List<String>) {
        if (words.isEmpty()) return
        token(keyword)
        number(words.size.toLong())
        words.forEach(::token)
    }

    private fun CommandBuilder.option(name: String, value: Long) {
        token(name)
        number(value)
    }

    private fun CommandBuilder.tokens(vararg words: String) {
        words.forEach(::token)
    }

    private fun property(field: String): String = PROPERTY + field

    private fun directionOf(field: SortField): String = "ASC".takeIf { field.isAscending } ?: "DESC"
}
