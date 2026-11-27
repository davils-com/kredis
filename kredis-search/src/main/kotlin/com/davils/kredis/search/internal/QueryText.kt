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

import com.davils.kredis.core.codec.Numbers
import com.davils.kredis.search.query.Query

internal object QueryText {
    private const val ESCAPE: Char = '\\'
    private const val UNDERSCORE: Char = '_'
    private const val NEGATIVE_INFINITY: String = "-inf"
    private const val POSITIVE_INFINITY: String = "+inf"
    private const val EXCLUSIVE: String = "("
    private const val QUOTE: String = "\""

    fun escaped(text: String): String = buildString {
        var index = 0
        while (index < text.length) {
            val point = text.codePointAt(index)
            if (!isWord(point)) append(ESCAPE)
            appendCodePoint(point)
            index += Character.charCount(point)
        }
    }

    fun render(query: Query): String = when (query) {
        Query.All -> "*"
        is Query.Term -> escaped(query.word)
        is Query.Phrase -> joined(parts = query.words.map(::escaped), separator = " ", prefix = QUOTE, postfix = QUOTE)
        is Query.Prefix -> "${escaped(query.start)}*"
        is Query.Fuzzy -> fuzzyOf(query)
        is Query.Range -> rangeOf(query)
        is Query.Tags -> joined(parts = query.values.map(::escaped), separator = " | ", prefix = "{", postfix = "}")
        is Query.InField -> "@${query.field}:${render(query.query)}"
        is Query.And -> joined(parts = query.queries.map(::render), separator = " ", prefix = "(", postfix = ")")
        is Query.Or -> joined(parts = query.queries.map(::render), separator = " | ", prefix = "(", postfix = ")")
        is Query.Not -> "-${render(query.query)}"
        is Query.Raw -> query.expression
    }

    private fun joined(parts: List<String>, separator: String, prefix: String, postfix: String): String =
        parts.joinToString(separator = separator, prefix = prefix, postfix = postfix)

    private fun isWord(point: Int): Boolean = Character.isLetterOrDigit(point) || point == UNDERSCORE.code

    private fun fuzzyOf(query: Query.Fuzzy): String {
        val marker = "%".repeat(query.distance)
        return "$marker${escaped(query.word)}$marker"
    }

    private fun rangeOf(query: Query.Range): String {
        val open = EXCLUSIVE.takeUnless { query.isInclusive }.orEmpty()
        val low = query.from?.let { bound -> open + Numbers.text(bound) } ?: NEGATIVE_INFINITY
        val high = query.to?.let { bound -> open + Numbers.text(bound) } ?: POSITIVE_INFINITY
        return "[$low $high]"
    }
}
