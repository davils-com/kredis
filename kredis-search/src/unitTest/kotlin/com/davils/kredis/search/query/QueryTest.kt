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

import com.davils.kredis.search.Limits
import com.davils.kredis.search.Search
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.fixture.INDEX
import com.davils.kredis.search.fixture.codes
import com.davils.kredis.search.fixture.wordsOf
import com.davils.kredis.search.internal.QueryText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val LOW: Double = 1.0
private const val HIGH: Double = 2.0
private const val TOO_FAR: Int = 4
private const val TITLE: String = "title"
private const val HIDDEN: String = "never-shown"
private const val MOST_PIECES: Int = 8
private const val SEARCH: String = "FT.SEARCH"
private const val QUERY_POSITION: Int = 2

private val PIECES: List<String> = listOf(
    " ", "|", "-", "@", ":", "(", ")", "{", "}", "[", "]", "\"", "'", "\\", "*", "%", "~", "$", ",", ".", ";", "!",
    "=", "<", ">", "^", "&", "+", "/", "?", "`", "\t", "\n", "a", "é", "😀", "x y",
)

private val ADVERSARIAL: Arb<String> = Arb.choice(
    Arb.string(),
    Arb.list(Arb.element(PIECES), 1..MOST_PIECES).map { pieces -> pieces.joinToString("") },
)

private fun unescaped(text: String): String = buildString {
    var isEscaped = false
    text.forEach { character ->
        val isMarker = character == '\\' && !isEscaped
        if (!isMarker) append(character)
        isEscaped = isMarker
    }
}

private fun isFullyEscaped(text: String): Boolean {
    var isEscaped = false
    var index = 0
    var isValid = true
    while (index < text.length) {
        val point = text.codePointAt(index)
        val isWord = Character.isLetterOrDigit(point) || point == '_'.code
        if (!isEscaped && !isWord && point != '\\'.code) isValid = false
        isEscaped = !isEscaped && point == '\\'.code
        index += Character.charCount(point)
    }
    return isValid && !isEscaped
}

private fun isWellFormed(text: String): Boolean = text.encodeToByteArray().decodeToString() == text

private suspend fun textOf(query: Query): String = wordsOf(Search.query(INDEX, query))[QUERY_POSITION]

private fun negated(query: Query, times: Int): Query {
    var negated = query
    repeat(times) { negated = !negated }
    return negated
}

class QueryTest : FunSpec({
    context("a query") {
        test("renders its words with the syntax escaped") {
            mapOf(
                Query.All to "*",
                term("a-b c") to "a\\-b\\ c",
                phrase("hello", "world") to "\"hello world\"",
                prefix("hel") to "hel*",
                fuzzy("word", 2) to "%%word%%",
                tagged("a", "b c") to "{a | b\\ c}",
                field(TITLE, term("x")) to "@title:x",
                raw("@a:[1 2]") to "@a:[1 2]",
                term("😀") to "\\😀",
            ).forEach { (query, text) -> textOf(query) shouldBe text }
        }

        test("renders numeric ranges") {
            textOf(between(from = LOW, to = HIGH)) shouldBe "[1.0 2.0]"
            textOf(atLeast(LOW)) shouldBe "[1.0 +inf]"
            textOf(atMost(HIGH)) shouldBe "[-inf 2.0]"
            textOf(Query.Range(from = LOW, to = HIGH, isInclusive = false)) shouldBe "[(1.0 (2.0]"
            textOf(atLeast(Double.NEGATIVE_INFINITY)) shouldBe "[-inf +inf]"
            textOf(Query.Range(from = null, to = null)) shouldBe "[-inf +inf]"
            textOf(Query.Range(from = LOW, to = null, isInclusive = false)) shouldBe "[(1.0 +inf]"
            textOf(Query.Range(from = null, to = HIGH, isInclusive = false)) shouldBe "[-inf (2.0]"
        }

        test("combines parts and flattens them") {
            textOf(term("a") and term("b") and term("c")) shouldBe "(a b c)"
            textOf(term("a") or term("b") or term("c")) shouldBe "(a | b | c)"
            textOf(term("a") and (term("b") and term("c"))) shouldBe "(a b c)"
            textOf(term("a") or (term("b") or term("c"))) shouldBe "(a | b | c)"
            textOf(!term("a")) shouldBe "-a"
            textOf(field(TITLE, term("a") or term("b"))) shouldBe "@title:(a | b)"
        }

        test("is a value that never shows a word") {
            term(HIDDEN) shouldBe term(HIDDEN)
            term(HIDDEN) shouldNotBe prefix(HIDDEN)
            term(HIDDEN) shouldNotBe Any()
            term(HIDDEN).hashCode() shouldBe term(HIDDEN).hashCode()
            term(HIDDEN).toString() shouldNotContain HIDDEN
            term(HIDDEN).toString() shouldBe "Query.Term"
            listOf(
                between(from = LOW, to = HIGH),
                !term("a"),
                term("a") and term("b"),
                term("a") or term("b"),
                field(TITLE, term("a")),
                fuzzy("a"),
                phrase("a"),
                tagged("a"),
                raw("a"),
                Query.All,
            ).forEach { query -> query.hashCode() shouldBe query.hashCode() }
            val both = term("a") and term("b")
            val either = term("a") or term("b")
            val neither = !term("a")

            both shouldBe (term("a") and term("b"))
            either shouldNotBe both
            neither shouldBe !term("a")
            between(from = LOW, to = HIGH) shouldBe between(from = LOW, to = HIGH)
            textOf(field("a_1", term("x"))) shouldBe "@a_1:x"
        }
    }

    context("an invalid query") {
        test("is refused before anything is sent") {
            listOf(
                fuzzy("word", 0),
                fuzzy("word", TOO_FAR),
                tagged(),
                term(""),
                prefix(""),
                phrase(),
                phrase("a", ""),
                between(from = Double.NaN, to = HIGH),
                atMost(Double.NaN),
                term("\uD83D"),
                Query.And(emptyList()),
                Query.Or(emptyList()),
            ).forEach { query -> Search.query(INDEX, query).codes() shouldBe listOf(ViolationCodes.INVALID_QUERY) }
            Search.query(INDEX, raw("")).codes() shouldBe listOf(ViolationCodes.TOO_LONG)
        }

        test("is refused when it nests too deep or has too many parts") {
            val deep = negated(term("a"), times = Limits.MAX_QUERY_DEPTH - 1)
            val tooDeep = !deep
            val most = Query.And(List(Limits.MAX_QUERY_PARTS - 1) { term("a") })
            val tooMany = Query.And(List(Limits.MAX_QUERY_PARTS) { term("a") })

            Search.query(INDEX, deep).isSuccess shouldBe true
            Search.query(INDEX, tooDeep).codes() shouldBe listOf(ViolationCodes.TOO_LONG)
            Search.query(INDEX, most).isSuccess shouldBe true
            Search.query(INDEX, tooMany).codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }

        test("is refused when its text is too long once escaped") {
            val longest = "a".repeat(Limits.MAX_QUERY_LENGTH)
            val escapedPastLimit = "-".repeat(Limits.MAX_QUERY_LENGTH / 2 + 1)

            Search.query(INDEX, term(longest)).isSuccess shouldBe true
            Search.query(INDEX, term(longest + "a")).codes() shouldBe listOf(ViolationCodes.TOO_LONG)
            Search.query(INDEX, term(escapedPastLimit)).codes() shouldBe listOf(ViolationCodes.TOO_LONG)
        }
    }

    context("an injection through a query") {
        test("cannot leave a term, a phrase, a prefix or a tag list") {
            textOf(term("x | @secret:{*}")) shouldBe """x\ \|\ \@secret\:\{\*\}"""
            textOf(phrase("a\" | @b:c")) shouldBe """"a\"\ \|\ \@b\:c""""
            textOf(phrase("a\\")) shouldBe """"a\\""""
            textOf(prefix("a) | (*")) shouldBe """a\)\ \|\ \(\**"""
            textOf(tagged("a} | @b:{c")) shouldBe """{a\}\ \|\ \@b\:\{c}"""
            textOf(fuzzy("%a%")) shouldBe "%\\%a\\%%"
        }

        test("cannot name a field that adds syntax") {
            val tooLong = "a".repeat(Limits.MAX_FIELD_LENGTH + 1)
            val names = listOf("title:x | @other", "", "a b", "@title", "a-b", "a\u0000", tooLong)
            names.forEach { name ->
                Search.query(INDEX, field(name, term("x"))).codes() shouldBe listOf(ViolationCodes.INVALID_FIELD)
            }
            Search.query(INDEX, field("a".repeat(Limits.MAX_FIELD_LENGTH), term("x"))).isSuccess shouldBe true
        }

        test("escapes every character that is not a letter, a digit or an underscore") {
            checkAll(ADVERSARIAL) { text ->
                val escaped = QueryText.escaped(text)
                isFullyEscaped(escaped) shouldBe true
                unescaped(escaped) shouldBe text
            }
        }

        test("keeps any text one term of the query") {
            checkAll(ADVERSARIAL, ADVERSARIAL) { first, second ->
                val outcome = Search.query(INDEX, term(first) and tagged(second))
                val isWellFormed = listOf(first, second).all { text -> text.isNotEmpty() && isWellFormed(text) }
                outcome.isSuccess shouldBe isWellFormed
                if (outcome.isSuccess) {
                    val words = wordsOf(outcome)
                    words.first() shouldBe SEARCH
                    words shouldContain "(${QueryText.escaped(first)} {${QueryText.escaped(second)}})"
                }
            }
        }
    }
})
