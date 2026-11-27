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

package com.davils.kredis.commands.sortedset

import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.VALUE_Y
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.decimal
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldBeRefused
import com.davils.kredis.commands.fixture.success
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration

private const val SCORE: Double = 1.0
private const val SCORE_TEXT: String = "1.0"
private const val ZRANGE: String = "ZRANGE"
private const val ZADD: String = "ZADD"
private const val WITH_SCORES: String = "WITHSCORES"
private const val BY_SCORE: String = "BYSCORE"
private const val BY_LEX: String = "BYLEX"
private const val REV: String = "REV"
private const val LIMIT: String = "LIMIT"
private const val HIGHEST: String = "+inf"
private const val MINUS_ONE: String = "-1"

private val SCORED: Scored = Scored(VALUE_X, SCORE)
private val ALL: Range.ByIndex = Range.ByIndex(start = 0, stop = -1)

private val conditions: Map<AddCondition, List<String>> = mapOf(
    AddCondition.Always to emptyList(),
    AddCondition.IfAbsent to listOf("NX"),
    AddCondition.IfPresent to listOf("XX"),
    AddCondition.IfGreater to listOf("GT"),
    AddCondition.IfLess to listOf("LT"),
    AddCondition.IfPresentAndGreater to listOf("XX", "GT"),
    AddCondition.IfPresentAndLess to listOf("XX", "LT"),
)

class SortedSetsTest : FunSpec({
    context("members") {
        test("adds members under every condition") {
            recorded(SortedSets.add(KEY_A, mapOf(VALUE_X to SCORE)), integer(1)) shouldBe
                Recorded(listOf(ZADD, A, SCORE_TEXT, X), success(1L))
            conditions.forEach { (condition, tokens) ->
                recorded(SortedSets.add(KEY_A, mapOf(VALUE_X to SCORE), condition), integer(0)).words shouldBe
                    listOf(ZADD, A) + tokens + listOf(SCORE_TEXT, X)
            }
            recorded(SortedSets.add(KEY_A, mapOf(VALUE_X to SCORE), isCountingChanges = true), integer(1))
                .words shouldBe listOf(ZADD, A, "CH", SCORE_TEXT, X)
        }

        test("changes scores and removes members") {
            recorded(SortedSets.increment(KEY_A, VALUE_X, SCORE), decimal(SCORE)) shouldBe
                Recorded(listOf("ZINCRBY", A, SCORE_TEXT, X), success(SCORE))
            recorded(SortedSets.remove(KEY_A, listOf(VALUE_X)), integer(1)).words shouldBe listOf("ZREM", A, X)
        }

        test("reads scores, sizes, counts and ranks") {
            recorded(SortedSets.score(KEY_A, VALUE_X), bulk(SCORE_TEXT)).result shouldBe success(SCORE)
            recorded(SortedSets.scores(KEY_A, listOf(VALUE_X, VALUE_Y)), elements(decimal(SCORE), NIL)).result shouldBe
                success(listOf(SCORE, null))
            recorded(SortedSets.size(KEY_A), integer(1)).words shouldBe listOf("ZCARD", A)
            recorded(SortedSets.count(KEY_A, ScoreBound.Lowest, ScoreBound.Exclusive(SCORE)), integer(1))
                .words shouldBe listOf("ZCOUNT", A, "-inf", "($SCORE_TEXT")
            recorded(SortedSets.rank(KEY_A, VALUE_X), integer(0)).words shouldBe listOf("ZRANK", A, X)
            recorded(SortedSets.rank(KEY_A, VALUE_X, isReversed = true), NIL) shouldBe
                Recorded(listOf("ZREVRANK", A, X), success(null))
        }

        test("refuses NaN as a score or a bound") {
            shouldThrow<IllegalArgumentException> { SortedSets.add(KEY_A, mapOf(VALUE_X to Double.NaN)) }
            shouldThrow<IllegalArgumentException> {
                SortedSets.count(KEY_A, ScoreBound.Inclusive(Double.NaN), ScoreBound.Highest)
            }
        }
    }

    context("ranges") {
        test("ranges by index, score and member") {
            recorded(SortedSets.range(KEY_A, ALL), elements(bulk(X))) shouldBe
                Recorded(listOf(ZRANGE, A, ZERO, MINUS_ONE), success(listOf(VALUE_X)))
            val byScore = Range.ByScore(ScoreBound.Inclusive(SCORE), ScoreBound.Highest, Limit(offset = 0, count = 1))
            recorded(SortedSets.range(KEY_A, byScore), elements()).words shouldBe
                listOf(ZRANGE, A, SCORE_TEXT, HIGHEST, BY_SCORE, LIMIT, ZERO, ONE)
            val byLex = Range.ByLex(LexBound.Inclusive(VALUE_X), LexBound.Exclusive(VALUE_Y))
            recorded(SortedSets.range(KEY_A, byLex), elements()).words shouldBe listOf(ZRANGE, A, "[x", "(y", BY_LEX)
            val open = Range.ByLex(LexBound.Lowest, LexBound.Highest, Limit(offset = 1, count = 1))
            recorded(SortedSets.range(KEY_A, open), elements()).words shouldBe
                listOf(ZRANGE, A, "-", "+", BY_LEX, LIMIT, ONE, ONE)
        }

        test("swaps the bounds of a reversed range as Redis expects") {
            val byScore = Range.ByScore(ScoreBound.Inclusive(SCORE), ScoreBound.Highest)
            recorded(SortedSets.range(KEY_A, byScore, isReversed = true), elements()).words shouldBe
                listOf(ZRANGE, A, HIGHEST, SCORE_TEXT, BY_SCORE, REV)
            val byLex = Range.ByLex(LexBound.Lowest, LexBound.Highest)
            recorded(SortedSets.range(KEY_A, byLex, isReversed = true), elements()).words shouldBe
                listOf(ZRANGE, A, "+", "-", BY_LEX, REV)
            recorded(SortedSets.range(KEY_A, ALL, isReversed = true), elements()).words shouldBe
                listOf(ZRANGE, A, ZERO, MINUS_ONE, REV)
        }

        test("reads scores from nested RESP3 pairs and flat RESP2 arrays") {
            recorded(SortedSets.rangeWithScores(KEY_A, ALL), elements(elements(bulk(X), decimal(SCORE)))) shouldBe
                Recorded(listOf(ZRANGE, A, ZERO, MINUS_ONE, WITH_SCORES), success(listOf(SCORED)))
            recorded(SortedSets.rangeWithScores(KEY_A, ALL), elements(bulk(X), bulk(SCORE_TEXT))).result shouldBe
                success(listOf(SCORED))
            recorded(SortedSets.rangeWithScores(KEY_A, ALL), elements()).result shouldBe success(emptyList())
        }

        test("refuses replies that are no pairs") {
            val replies = listOf(
                integer(1),
                elements(bulk(X)),
                elements(elements(bulk(X))),
                elements(elements(integer(1), decimal(SCORE))),
                elements(elements(bulk(X), bulk(X))),
            )

            replies.forEach { reply -> recorded(SortedSets.rangeWithScores(KEY_A, ALL), reply).shouldBeRefused() }
        }
    }

    context("popping") {
        test("pops the lowest and highest members") {
            recorded(SortedSets.popMin(KEY_A), elements(elements(bulk(X), decimal(SCORE)))) shouldBe
                Recorded(listOf("ZPOPMIN", A, ONE), success(listOf(SCORED)))
            recorded(SortedSets.popMax(KEY_A), elements()).words shouldBe listOf("ZPOPMAX", A, ONE)
        }

        test("blocks until a member arrives") {
            recorded(
                SortedSets.blockingPopMin(listOf(KEY_A, KEY_B), Duration.INFINITE),
                elements(bulk(A), bulk(X), decimal(SCORE)),
            ) shouldBe Recorded(listOf("BZPOPMIN", A, B, ZERO), success(KeyedScored(KEY_A, SCORED)))
            recorded(SortedSets.blockingPopMax(listOf(KEY_A), Duration.INFINITE), NIL) shouldBe
                Recorded(listOf("BZPOPMAX", A, ZERO), success(null))
        }

        test("refuses a blocking pop of the wrong shape") {
            val replies = listOf(
                integer(1),
                elements(bulk(A)),
                elements(integer(1), bulk(X), decimal(SCORE)),
                elements(bulk(A), bulk(X), bulk(X)),
            )

            replies.forEach { reply ->
                recorded(SortedSets.blockingPopMax(listOf(KEY_A), Duration.INFINITE), reply).shouldBeRefused()
            }
        }
    }
})
