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

package com.davils.kredis.search

import com.davils.kredis.core.command.Key
import com.davils.kredis.search.fixture.INDEX
import com.davils.kredis.search.fixture.codes
import com.davils.kredis.search.fixture.wordsOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll

private const val HALF: Double = 0.5
private const val SUGGEST: String = "FT.SUGGET"
private const val SUGGESTION_ADD: String = "FT.SUGADD"
private const val DICTIONARY: String = "d"
private const val GROUP: String = "g"
private const val INJECTED: String = "x MAX 0 WITHSCORES"
private const val OPTION: String = "skipinitialscan"
private const val SYNUPDATE: String = "FT.SYNUPDATE"

private val KEY: Key = Key.of("s")

class HelpersTest : FunSpec({
    context("dictionaries") {
        test("send their terms one argument each") {
            wordsOf(
                Dictionaries.add(DICTIONARY, listOf("a", INJECTED)),
            ) shouldBe listOf("FT.DICTADD", DICTIONARY, "a", INJECTED)
            wordsOf(Dictionaries.delete(DICTIONARY, listOf("a"))) shouldBe listOf("FT.DICTDEL", DICTIONARY, "a")
            wordsOf(Dictionaries.dump(DICTIONARY)) shouldBe listOf("FT.DICTDUMP", DICTIONARY)
        }

        test("refuse invalid names and terms and check the terms at the limit and one past it") {
            val most = List(Limits.MAX_TERMS) { "t" }

            val unnamed = Dictionaries.add(" ", emptyList())

            unnamed.codes() shouldBe listOf(ViolationCodes.INVALID_NAME, ViolationCodes.TOO_MANY)
            Dictionaries.delete(DICTIONARY, listOf("", "\uD83D")).codes() shouldBe
                listOf(ViolationCodes.INVALID_TERM, ViolationCodes.INVALID_TERM)
            Dictionaries.dump("").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Dictionaries.add(DICTIONARY, most).isSuccess shouldBe true
            Dictionaries.add(DICTIONARY, most + "t").codes() shouldBe listOf(ViolationCodes.TOO_MANY)
            Dictionaries.add(DICTIONARY, listOf("t".repeat(Limits.MAX_TERM_LENGTH))).isSuccess shouldBe true
            Dictionaries.add(DICTIONARY, listOf("t".repeat(Limits.MAX_TERM_LENGTH + 1))).codes() shouldBe
                listOf(ViolationCodes.INVALID_TERM)
        }
    }

    context("suggestions") {
        test("send their arguments in order") {
            mapOf(
                Suggestions.add(KEY, "x", HALF) to listOf(SUGGESTION_ADD, "s", "x", "0.5"),
                Suggestions.add(key = KEY, text = INJECTED, score = HALF, isIncrement = true) to
                    listOf(SUGGESTION_ADD, "s", INJECTED, "0.5", "INCR"),
                Suggestions.get(KEY, "x") to listOf(SUGGEST, "s", "x", "MAX", "5"),
                Suggestions.get(key = KEY, prefix = INJECTED, isFuzzy = true, isWithScores = true) to
                    listOf(SUGGEST, "s", INJECTED, "FUZZY", "WITHSCORES", "MAX", "5"),
                Suggestions.delete(KEY, "x") to listOf("FT.SUGDEL", "s", "x"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
            wordsOf(Suggestions.count(KEY)) shouldBe listOf("FT.SUGLEN", "s")
        }

        test("refuse invalid texts, scores and counts") {
            val empty = Suggestions.add(KEY, "", Double.NaN)
            empty.codes() shouldBe listOf(ViolationCodes.INVALID_TERM, ViolationCodes.INVALID_NUMBER)
            Suggestions.add(KEY, "x", -HALF).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Suggestions.add(KEY, "x", Double.POSITIVE_INFINITY).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Suggestions.get(KEY, "x", max = 0).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Suggestions.get(KEY, "x", max = Limits.MAX_SUGGESTIONS).isSuccess shouldBe true
            val tooMany = Suggestions.get(KEY, "x", max = Limits.MAX_SUGGESTIONS + 1)
            tooMany.codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Suggestions.delete(KEY, "").codes() shouldBe listOf(ViolationCodes.INVALID_TERM)
        }
    }

    context("synonyms") {
        test("send their terms one argument each") {
            wordsOf(Synonyms.update(index = INDEX, group = GROUP, terms = listOf("a", INJECTED))) shouldBe
                listOf(SYNUPDATE, INDEX, GROUP, "a", INJECTED)
            wordsOf(Synonyms.dump(INDEX)) shouldBe listOf("FT.SYNDUMP", INDEX)
        }

        test("refuse invalid names and terms") {
            Synonyms.update(index = " ", group = "", terms = emptyList()).codes() shouldBe
                listOf(ViolationCodes.INVALID_NAME, ViolationCodes.INVALID_NAME, ViolationCodes.TOO_MANY)
            Synonyms.dump("").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
        }

        test("refuse a first term the server reads as its option in any case") {
            checkAll(Arb.list(Arb.boolean(), OPTION.length..OPTION.length)) { uppers ->
                val letters = OPTION.mapIndexed { index, letter ->
                    letter.uppercaseChar().takeIf { uppers[index] } ?: letter
                }
                val shown = letters.joinToString(separator = "")
                Synonyms.update(index = INDEX, group = GROUP, terms = listOf(shown, "a")).codes() shouldBe
                    listOf(ViolationCodes.RESERVED_WORD)
            }
            val later = Synonyms.update(index = INDEX, group = GROUP, terms = listOf("a", OPTION))
            wordsOf(later) shouldBe listOf(SYNUPDATE, INDEX, GROUP, "a", OPTION)
            wordsOf(Synonyms.update(index = INDEX, group = OPTION, terms = listOf("skipinitialscans"))) shouldBe
                listOf(SYNUPDATE, INDEX, OPTION, "skipinitialscans")
        }
    }
})
