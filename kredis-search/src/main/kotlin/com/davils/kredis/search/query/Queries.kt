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

/**
 * A word, escaped.
 *
 * @param word the word; it must not be empty.
 * @return the query.
 * @since 1.0.0
 */
public fun term(word: String): Query = Query.Term(word)

/**
 * Words in this order, each escaped.
 *
 * @param words the words; at least one, none empty.
 * @return the query.
 * @since 1.0.0
 */
public fun phrase(vararg words: String): Query = Query.Phrase(words.toList())

/**
 * Words that start with [start], escaped.
 *
 * @param start the prefix; it must not be empty.
 * @return the query.
 * @since 1.0.0
 */
public fun prefix(start: String): Query = Query.Prefix(start)

/**
 * Words within [distance] edits of [word], escaped.
 *
 * @param word the word; it must not be empty.
 * @param distance the most edits, from 1 to `Limits.MAX_FUZZY_DISTANCE`.
 * @return the query.
 * @since 1.0.0
 */
public fun fuzzy(word: String, distance: Int = 1): Query = Query.Fuzzy(word, distance)

/**
 * Numbers from [from] to [to], both included.
 *
 * @param from the lower bound, not NaN.
 * @param to the upper bound, not NaN.
 * @return the query.
 * @since 1.0.0
 */
public fun between(from: Double, to: Double): Query = Query.Range(from, to)

/**
 * Numbers from [bound] up.
 *
 * @param bound the lower bound, not NaN.
 * @return the query.
 * @since 1.0.0
 */
public fun atLeast(bound: Double): Query = Query.Range(bound, null)

/**
 * Numbers up to [bound].
 *
 * @param bound the upper bound, not NaN.
 * @return the query.
 * @since 1.0.0
 */
public fun atMost(bound: Double): Query = Query.Range(null, bound)

/**
 * Any of the [values] of a tag field, each escaped.
 *
 * @param values the values; at least one, none empty.
 * @return the query.
 * @since 1.0.0
 */
public fun tagged(vararg values: String): Query = Query.Tags(values.toList())

/**
 * [query] within the field [name].
 *
 * @param name the name of the field, 1 to `Limits.MAX_FIELD_LENGTH` letters, digits and underscores.
 * @param query the query.
 * @return the query.
 * @since 1.0.0
 */
public fun field(name: String, query: Query): Query = Query.InField(name, query)

/**
 * A query sent as it is, neither escaped nor checked beyond its length; it must never be built from input.
 *
 * @param expression the query in the syntax of the search.
 * @return the query.
 * @since 1.0.0
 */
public fun raw(expression: String): Query = Query.Raw(expression)

/**
 * Both queries match; nested conjunctions are flattened.
 *
 * @receiver the first query.
 * @param other the second query.
 * @return the query.
 * @since 1.0.0
 */
public infix fun Query.and(other: Query): Query = Query.And(andParts(this) + andParts(other))

/**
 * Either query matches; nested disjunctions are flattened.
 *
 * @receiver the first query.
 * @param other the second query.
 * @return the query.
 * @since 1.0.0
 */
public infix fun Query.or(other: Query): Query = Query.Or(orParts(this) + orParts(other))

/**
 * The query does not match.
 *
 * @receiver the query.
 * @return the query.
 * @since 1.0.0
 */
public operator fun Query.not(): Query = Query.Not(this)

private fun andParts(query: Query): List<Query> {
    if (query is Query.And) return query.queries
    return listOf(query)
}

private fun orParts(query: Query): List<Query> {
    if (query is Query.Or) return query.queries
    return listOf(query)
}
