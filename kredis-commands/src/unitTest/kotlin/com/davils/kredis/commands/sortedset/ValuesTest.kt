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

import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.SECRET_KEY
import com.davils.kredis.commands.fixture.SECRET_VALUE
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val SCORE: Double = 1.0
private const val OTHER: Double = 2.0

class ValuesTest : FunSpec({
    context("a scored member") {
        test("compares its member and its score and never shows the member") {
            val scored = Scored(SECRET_VALUE, SCORE)

            scored shouldEqualOnly Scored(SECRET_VALUE, SCORE)
            scored shouldDifferFrom listOf(Scored(VALUE_X, SCORE), Scored(SECRET_VALUE, OTHER))
            KeyedScored(SECRET_KEY, scored) shouldEqualOnly KeyedScored(SECRET_KEY, scored)
            KeyedScored(SECRET_KEY, scored) shouldDifferFrom listOf(
                KeyedScored(KEY_A, scored),
                KeyedScored(SECRET_KEY, Scored(SECRET_VALUE, OTHER)),
            )
        }
    }

    context("bounds") {
        test("compare their scores and members") {
            ScoreBound.Inclusive(SCORE) shouldEqualOnly ScoreBound.Inclusive(SCORE)
            ScoreBound.Inclusive(SCORE) shouldDifferFrom listOf(ScoreBound.Inclusive(OTHER))
            ScoreBound.Exclusive(SCORE) shouldEqualOnly ScoreBound.Exclusive(SCORE)
            ScoreBound.Exclusive(SCORE) shouldDifferFrom listOf(ScoreBound.Exclusive(OTHER))
            LexBound.Inclusive(SECRET_VALUE) shouldEqualOnly LexBound.Inclusive(SECRET_VALUE)
            LexBound.Inclusive(SECRET_VALUE) shouldDifferFrom listOf(LexBound.Inclusive(VALUE_X))
            LexBound.Exclusive(SECRET_VALUE) shouldEqualOnly LexBound.Exclusive(SECRET_VALUE)
            LexBound.Exclusive(SECRET_VALUE) shouldDifferFrom listOf(LexBound.Exclusive(VALUE_X))
            ScoreBound.Lowest.toString() shouldBe "Lowest"
            ScoreBound.Highest.toString() shouldBe "Highest"
            LexBound.Lowest.toString() shouldBe "Lowest"
            LexBound.Highest.toString() shouldBe "Highest"
        }
    }

    context("ranges and limits") {
        test("compare every part") {
            val limit = Limit(offset = 0, count = 1)

            limit shouldEqualOnly Limit(offset = 0, count = 1)
            limit shouldDifferFrom listOf(Limit(offset = 1, count = 1), Limit(offset = 0, count = 2))
            Range.ByIndex(start = 0, stop = 1) shouldEqualOnly Range.ByIndex(start = 0, stop = 1)
            Range.ByIndex(
                start = 0,
                stop = 1,
            ) shouldDifferFrom listOf(Range.ByIndex(start = 1, stop = 1), Range.ByIndex(start = 0, stop = 2))
            Range.ByScore(
                ScoreBound.Lowest,
                ScoreBound.Highest,
                limit,
            ) shouldEqualOnly Range.ByScore(ScoreBound.Lowest, ScoreBound.Highest, limit)
            Range.ByScore(ScoreBound.Lowest, ScoreBound.Highest, limit) shouldDifferFrom listOf(
                Range.ByScore(ScoreBound.Highest, ScoreBound.Highest, limit),
                Range.ByScore(ScoreBound.Lowest, ScoreBound.Lowest, limit),
                Range.ByScore(ScoreBound.Lowest, ScoreBound.Highest),
            )
            Range.ByLex(
                LexBound.Lowest,
                LexBound.Highest,
                limit,
            ) shouldEqualOnly Range.ByLex(LexBound.Lowest, LexBound.Highest, limit)
            Range.ByLex(LexBound.Lowest, LexBound.Highest, limit) shouldDifferFrom listOf(
                Range.ByLex(LexBound.Highest, LexBound.Highest, limit),
                Range.ByLex(LexBound.Lowest, LexBound.Lowest, limit),
                Range.ByLex(LexBound.Lowest, LexBound.Highest),
            )
        }
    }
})
