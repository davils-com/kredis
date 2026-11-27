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

/**
 * Counts the documents of a group.
 *
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun count(alias: String? = null): Reducer =
    Reducer(function = "COUNT", field = null, extra = emptyList(), alias = alias)

/**
 * Counts the distinct values of [field] in a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun countDistinct(field: String, alias: String? = null): Reducer =
    reducer(function = "COUNT_DISTINCT", field = field, alias = alias)

/**
 * Sums [field] over a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun sum(field: String, alias: String? = null): Reducer = reducer(function = "SUM", field = field, alias = alias)

/**
 * Averages [field] over a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun average(field: String, alias: String? = null): Reducer =
    reducer(function = "AVG", field = field, alias = alias)

/**
 * The smallest value of [field] in a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun minimum(field: String, alias: String? = null): Reducer =
    reducer(function = "MIN", field = field, alias = alias)

/**
 * The largest value of [field] in a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun maximum(field: String, alias: String? = null): Reducer =
    reducer(function = "MAX", field = field, alias = alias)

/**
 * The value of [field] below which [quantile] of a group lies.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param quantile the fraction, between 0 and 1; it is checked when the command is built.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun quantile(field: String, quantile: Double, alias: String? = null): Reducer =
    Reducer(function = "QUANTILE", field = field, extra = listOf(quantile), alias = alias)

/**
 * The standard deviation of [field] in a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun standardDeviation(field: String, alias: String? = null): Reducer =
    reducer(function = "STDDEV", field = field, alias = alias)

/**
 * The distinct values of [field] in a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun distinctValues(field: String, alias: String? = null): Reducer =
    reducer(function = "TOLIST", field = field, alias = alias)

/**
 * The first value of [field] in a group.
 *
 * @param field the name of the field, letters, digits and underscores.
 * @param alias the name of the result, or `null`.
 * @return the reducer.
 * @since 1.0.0
 */
public fun firstValue(field: String, alias: String? = null): Reducer =
    reducer(function = "FIRST_VALUE", field = field, alias = alias)

private fun reducer(function: String, field: String, alias: String?): Reducer =
    Reducer(function = function, field = field, extra = emptyList(), alias = alias)
