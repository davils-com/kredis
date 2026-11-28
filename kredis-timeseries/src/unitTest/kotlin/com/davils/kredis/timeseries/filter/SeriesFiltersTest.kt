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

package com.davils.kredis.timeseries.filter

import com.davils.kredis.timeseries.Limits
import com.davils.kredis.timeseries.TimeSeries
import com.davils.kredis.timeseries.ViolationCodes
import com.davils.kredis.timeseries.fixture.codes
import com.davils.kredis.timeseries.fixture.wordsOf
import com.davils.kredis.timeseries.internal.LabelRules
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainOnly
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

private const val REGION: String = "region"
private const val EU: String = "eu"
private const val US: String = "us"
private const val HIDDEN: String = "never-shown"
private const val QUERY: String = "TS.QUERYINDEX"
private const val MOST_PIECES: Int = 6
private const val FILTER: String = "FILTER"
private const val GROUPBY: String = "GROUPBY"

private val PIECES: List<String> = listOf(
    "=", "!", "!=", "(", ")", ",", " ", "\t", "\n", "\u0000", FILTER, "filter", GROUPBY, "a", "é", "\uD83D",
)

private val ADVERSARIAL: Arb<String> = Arb.choice(
    Arb.string(),
    Arb.list(Arb.element(PIECES), 0..MOST_PIECES).map { pieces -> pieces.joinToString("") },
)

class SeriesFiltersTest : FunSpec({
    context("a filter") {
        test("renders the syntax of a label match") {
            mapOf(
                REGION equalTo EU to "region=eu",
                REGION notEqualTo EU to "region!=eu",
                REGION among listOf(EU, US) to "region=(eu,us)",
                REGION notAmong listOf(EU, US) to "region!=(eu,us)",
                present(REGION) to "region!=",
                absent(REGION) to "region=",
            ).forEach { (filter, text) ->
                wordsOf(
                    TimeSeries.keys(listOf(REGION equalTo EU, filter)),
                ).last() shouldBe text
            }
        }

        test("tells whether it matches series on its own") {
            listOf(REGION equalTo EU, REGION among listOf(EU)).all(SeriesFilter::isMatching) shouldBe true
            listOf(REGION notEqualTo EU, REGION notAmong listOf(EU), present(REGION), absent(REGION))
                .none(SeriesFilter::isMatching) shouldBe true
        }

        test("is a value that never shows its values") {
            val filter = REGION equalTo HIDDEN

            filter shouldBe (REGION equalTo HIDDEN)
            filter shouldNotBe (REGION notEqualTo HIDDEN)
            filter shouldNotBe (REGION equalTo EU)
            filter shouldNotBe ("zone" equalTo HIDDEN)
            filter shouldNotBe Any()
            filter.hashCode() shouldBe (REGION equalTo HIDDEN).hashCode()
            filter.toString() shouldNotContain HIDDEN
            filter.toString() shouldBe "Equal(label=region, 1 values)"
            (REGION among listOf(HIDDEN)).toString() shouldNotContain HIDDEN
        }
    }

    context("an injection through a filter") {
        test("is refused when a name or a value would add a condition") {
            val texts = listOf(" ", "", "a=b", "a!", "a(b", "a)", "a,b", "a b", "a\nb", "a\u0000b", FILTER, "groupby")
            texts.forEach { text ->
                TimeSeries.keys(listOf(text equalTo EU)).codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
                TimeSeries.keys(listOf(REGION equalTo EU, REGION notEqualTo text)).codes() shouldBe
                    listOf(ViolationCodes.INVALID_LABEL)
            }
            val blank = TimeSeries.keys(listOf(REGION equalTo EU, present(" ")))
            val syntax = TimeSeries.keys(listOf(REGION equalTo EU, absent("a=b")))

            blank.codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
            syntax.codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
            TimeSeries.keys(listOf(REGION among listOf("eu,us"))).codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
            TimeSeries.keys(listOf(REGION among listOf("eu)", "(us"))).codes() shouldBe
                listOf(ViolationCodes.INVALID_LABEL)
        }

        test("is refused for a list without values or with too many") {
            val most = List(Limits.MAX_FILTER_VALUES) { EU }

            val empty = TimeSeries.keys(listOf(REGION among emptyList()))

            empty.codes() shouldContainOnly listOf(ViolationCodes.INVALID_FILTER)
            TimeSeries.keys(listOf(REGION equalTo EU, REGION notAmong emptyList())).codes() shouldBe
                listOf(ViolationCodes.INVALID_FILTER)
            TimeSeries.keys(listOf(REGION among most)).isSuccess shouldBe true
            TimeSeries.keys(listOf(REGION among most + EU)).codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }

        test("never changes the structure of a command, whatever the text") {
            checkAll(ADVERSARIAL, ADVERSARIAL) { name, value ->
                val outcome = TimeSeries.keys(listOf(name equalTo value))
                val isValid = LabelRules.isValid(name) && LabelRules.isValid(value)
                outcome.isSuccess shouldBe isValid
                if (isValid) wordsOf(outcome) shouldBe listOf(QUERY, "$name=$value")
            }
        }

        test("never lets a valid label hold syntax or spell a keyword") {
            checkAll(ADVERSARIAL) { text ->
                val isValid = LabelRules.isValid(text)
                val isSyntax = text.any { character -> character in "=!()," || character.isWhitespace() }
                val isKeyword = text.uppercase() in setOf(FILTER, GROUPBY)
                if (isValid) (isSyntax || isKeyword || text.isEmpty()) shouldBe false
            }
        }
    }
})
