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

import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.search.fixture.bulk
import com.davils.kredis.search.fixture.decimal
import com.davils.kredis.search.fixture.decoded
import com.davils.kredis.search.fixture.list
import com.davils.kredis.search.fixture.map
import com.davils.kredis.search.fixture.number
import com.davils.kredis.search.fixture.rejectsAll
import com.davils.kredis.search.result.SpellSuggestion
import com.davils.kredis.search.result.Suggestion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain

private const val SCORE: Double = 0.5
private const val RESULTS: String = "results"
private const val TERM: String = "TERM"
private const val TYPO: String = "dume"
private const val WORD: String = "dune"

private val DUNE: Map<String, List<SpellSuggestion>> = mapOf(TYPO to listOf(SpellSuggestion(WORD, SCORE)))

class HelperDecodersTest : FunSpec({
    context("spelling suggestions") {
        test("are read from RESP3 maps and RESP2 lists") {
            val mapped = map(RESULTS to map(TYPO to list(map(WORD to decimal(SCORE)))))
            val flat = list(list(bulk(TERM), bulk(TYPO), list(list(bulk("0.5"), bulk(WORD)))))

            HelperDecoders.spelling.decode(mapped) shouldBe decoded(DUNE)
            HelperDecoders.spelling.decode(flat) shouldBe decoded(DUNE)
            HelperDecoders.spelling.decode(
                map(RESULTS to map(TYPO to list())),
            ) shouldBe decoded(mapOf(TYPO to emptyList()))
        }

        test("are rejected when a term is malformed") {
            HelperDecoders.spelling.rejectsAll(
                Reply.Status("OK"),
                map(RESULTS to number(1)),
                map(RESULTS to map(TYPO to number(1))),
                map(RESULTS to map(TYPO to list(map(WORD to bulk("x"))))),
                map(RESULTS to map(TYPO to list(number(1)))),
                list(list(bulk(TERM), bulk(TYPO))),
                list(list(bulk("OTHER"), bulk(TYPO), list())),
                list(list(bulk(TERM), bulk(TYPO), number(1))),
                list(list(bulk(TERM), list(), list())),
                list(list(bulk(TERM), bulk(TYPO), list(list(bulk("x"), bulk(WORD))))),
                list(list(bulk(TERM), bulk(TYPO), list(list(bulk("0.5"), list())))),
                list(list(bulk(TERM), bulk(TYPO), list(list(bulk("0.5"))))),
                list(list(bulk(TERM), bulk(TYPO), list(number(1)))),
                list(number(1)),
                map("other" to list()),
                Reply.Entries(listOf(ReplyEntry(key = number(1), value = list()))),
            )
        }

        test("are values that never show the term") {
            val suggestion = SpellSuggestion(WORD, SCORE)

            suggestion shouldNotBe SpellSuggestion(TYPO, SCORE)
            suggestion shouldNotBe Any()
            suggestion.hashCode() shouldBe SpellSuggestion(WORD, SCORE).hashCode()
            suggestion.toString() shouldNotContain WORD
        }
    }

    context("suggestions") {
        test("are read with and without scores") {
            HelperDecoders.suggestions(isWithScores = false).decode(list(bulk("a"))) shouldBe
                decoded(listOf(Suggestion("a", null)))
            HelperDecoders.suggestions(isWithScores = true).decode(list(bulk("a"), bulk("0.5"))) shouldBe
                decoded(listOf(Suggestion("a", SCORE)))
            HelperDecoders.suggestions(isWithScores = true).decode(list(bulk("a"), number(1))) shouldBe
                decoded(listOf(Suggestion("a", 1.0)))
            HelperDecoders.suggestions(isWithScores = false).decode(Reply.Nil) shouldBe decoded(emptyList())
        }

        test("are rejected when a suggestion is malformed") {
            HelperDecoders.suggestions(isWithScores = true).rejectsAll(list(bulk("a")), list(bulk("a"), bulk("x")))
            HelperDecoders.suggestions(isWithScores = false).rejectsAll(list(list()), Reply.Status("OK"))
        }

        test("are values that never show the text") {
            val suggestion = Suggestion(WORD, SCORE)

            suggestion shouldNotBe Suggestion(WORD, null)
            suggestion shouldNotBe Any()
            suggestion.hashCode() shouldBe Suggestion(WORD, SCORE).hashCode()
            suggestion.toString() shouldBe "Suggestion(isScored=true)"
        }
    }

    context("synonyms") {
        test("are read from maps and flat lists") {
            val expected = mapOf("boy" to listOf("g"))

            HelperDecoders.synonyms.decode(map("boy" to list(bulk("g")))) shouldBe decoded(expected)
            HelperDecoders.synonyms.decode(list(bulk("boy"), list(bulk("g")))) shouldBe decoded(expected)
        }

        test("are rejected when a group is malformed") {
            HelperDecoders.synonyms.rejectsAll(number(1), map("boy" to number(1)), list(list(), list(bulk("g"))))
        }
    }
})
