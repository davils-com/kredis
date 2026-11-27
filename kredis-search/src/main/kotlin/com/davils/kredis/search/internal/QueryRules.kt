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

import com.davils.kredis.search.Limits
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.query.Query

internal object QueryRules {
    private val tooMany = QueryProblem(
        "must have at most ${Limits.MAX_QUERY_PARTS} parts",
        ViolationCodes.TOO_MANY,
    )
    private val tooDeep = QueryProblem(
        "must nest at most ${Limits.MAX_QUERY_DEPTH} levels deep",
        ViolationCodes.TOO_LONG,
    )
    private val emptyWord = invalid("must not hold an empty word or text with an unpaired surrogate")
    private val emptyList = invalid("must not hold a phrase, a tag list or a combination without parts")
    private val distance = invalid("must keep fuzzy distances between 1 and ${Limits.MAX_FUZZY_DISTANCE}")
    private val notANumber = invalid("must not hold NaN in a range")
    private val field = QueryProblem(
        "must name fields with 1 to ${Limits.MAX_FIELD_LENGTH} letters, digits and underscores",
        ViolationCodes.INVALID_FIELD,
    )

    fun problemsOf(root: Query): List<QueryProblem> {
        val problems = mutableListOf<QueryProblem>()
        val pending = ArrayDeque<Pair<Query, Int>>()
        pending.addLast(root to 1)
        var count = 0
        while (pending.isNotEmpty()) {
            val (query, depth) = pending.removeLast()
            count++
            val overflow = tooMany.takeIf { count > Limits.MAX_QUERY_PARTS } ?: tooDeep.takeIf {
                depth > Limits.MAX_QUERY_DEPTH
            }
            if (overflow != null) {
                problems += overflow
                break
            }
            problems += problemsOfPart(query)
            childrenOf(query).forEach { child -> pending.addLast(child to depth + 1) }
        }
        return problems
    }

    private fun problemsOfPart(query: Query): List<QueryProblem> = when (query) {
        Query.All -> emptyList()
        is Query.Term -> listOfNotNull(emptyWord.unless(Words.isWord(query.word)))
        is Query.Phrase -> listOfNotNull(words(query.words))
        is Query.Prefix -> listOfNotNull(emptyWord.unless(Words.isWord(query.start)))
        is Query.Fuzzy -> fuzzy(query)
        is Query.Range -> listOfNotNull(notANumber.unless(query.from?.isNaN() != true && query.to?.isNaN() != true))
        is Query.Tags -> listOfNotNull(words(query.values))
        is Query.InField -> listOfNotNull(field.unless(Words.isField(query.field)))
        is Query.And -> listOfNotNull(emptyList.unless(query.queries.isNotEmpty()))
        is Query.Or -> listOfNotNull(emptyList.unless(query.queries.isNotEmpty()))
        is Query.Not -> emptyList()
        is Query.Raw -> emptyList()
    }

    private fun childrenOf(query: Query): List<Query> = when (query) {
        is Query.InField -> listOf(query.query)

        is Query.And -> query.queries

        is Query.Or -> query.queries

        is Query.Not -> listOf(query.query)

        Query.All, is Query.Term, is Query.Phrase, is Query.Prefix, is Query.Fuzzy, is Query.Range, is Query.Tags,
        is Query.Raw,
        -> emptyList()
    }

    private fun words(words: List<String>): QueryProblem? {
        if (words.isEmpty()) return emptyList
        return emptyWord.unless(words.all(Words::isWord))
    }

    private fun fuzzy(query: Query.Fuzzy): List<QueryProblem> = listOfNotNull(
        emptyWord.unless(Words.isWord(query.word)),
        distance.unless(query.distance in 1..Limits.MAX_FUZZY_DISTANCE),
    )

    private fun invalid(message: String): QueryProblem = QueryProblem(message, ViolationCodes.INVALID_QUERY)

    private fun QueryProblem.unless(isValid: Boolean): QueryProblem? = takeUnless { isValid }
}
