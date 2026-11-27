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

package com.davils.kredis.probabilistic.countmin

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.fixture.A
import com.davils.kredis.probabilistic.fixture.B
import com.davils.kredis.probabilistic.fixture.KEY
import com.davils.kredis.probabilistic.fixture.OTHER
import com.davils.kredis.probabilistic.fixture.codes
import com.davils.kredis.probabilistic.fixture.decoded
import com.davils.kredis.probabilistic.fixture.map
import com.davils.kredis.probabilistic.fixture.number
import com.davils.kredis.probabilistic.fixture.rejectsAll
import com.davils.kredis.probabilistic.fixture.values
import com.davils.kredis.probabilistic.fixture.wordsOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val WIDTH: Long = 100
private const val DEPTH: Long = 5
private const val RATE: Double = 0.01
private const val TWICE: Long = 2
private const val MERGE: String = "CMS.MERGE"
private const val WEIGHTS: String = "WEIGHTS"

private fun info(count: Long): CountMinInfo = CountMinInfo(width = WIDTH, depth = DEPTH, count = count)

class CountMinTest : FunSpec({
    context("the commands of a count-min sketch") {
        test("send their arguments in order") {
            mapOf(
                CountMin.createByDimensions(
                    KEY,
                    width = WIDTH,
                    depth = DEPTH,
                ) to listOf("CMS.INITBYDIM", "k", "100", "5"),
                CountMin.createByProbability(
                    KEY,
                    error = RATE,
                    probability = RATE,
                ) to listOf("CMS.INITBYPROB", "k", "0.01", "0.01"),
                CountMin.increment(KEY, mapOf(A to 1, B to TWICE)) to listOf("CMS.INCRBY", "k", "a", "1", "b", "2"),
                CountMin.query(KEY, listOf(A)) to listOf("CMS.QUERY", "k", "a"),
                CountMin.merge(KEY, listOf(OTHER)) to listOf(MERGE, "k", "1", "o"),
                CountMin.merge(KEY, listOf(OTHER), weights = listOf(TWICE)) to
                    listOf(MERGE, "k", "1", "o", WEIGHTS, "2"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
            wordsOf(CountMin.info(KEY)) shouldBe listOf("CMS.INFO", "k")
        }

        test("keep sources as keys and items as values") {
            val merge = CountMin.merge(KEY, listOf(Key.of(WEIGHTS)))

            wordsOf(merge) shouldBe listOf(MERGE, "k", "1", WEIGHTS)
            wordsOf(CountMin.query(KEY, listOf(Value.of(WEIGHTS)))) shouldBe listOf("CMS.QUERY", "k", WEIGHTS)
        }
    }

    context("invalid input") {
        test("is reported at once") {
            CountMin.createByDimensions(KEY, width = 0, depth = 0).codes() shouldBe
                listOf(ViolationCodes.INVALID_SIZE, ViolationCodes.INVALID_SIZE)
            CountMin.createByProbability(KEY, error = 0.0, probability = 1.0).codes() shouldBe
                listOf(ViolationCodes.INVALID_RATE, ViolationCodes.INVALID_RATE)
            CountMin.merge(KEY, emptyList(), weights = listOf(1)).codes() shouldBe
                listOf(ViolationCodes.INVALID_ITEMS, ViolationCodes.MISMATCH)
            CountMin.increment(KEY, mapOf(A to -1)).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            CountMin.increment(KEY, emptyMap()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            CountMin.query(KEY, emptyList()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
        }

        test("is checked against the most items at the limit and one past it") {
            val sources = List(Limits.MAX_ITEMS) { OTHER }

            CountMin.merge(KEY, sources).isSuccess shouldBe true
            CountMin.merge(KEY, sources + OTHER).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            CountMin.query(KEY, values(Limits.MAX_ITEMS)).isSuccess shouldBe true
            CountMin.query(KEY, values(Limits.MAX_ITEMS + 1)).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
        }
    }

    context("the info of a count-min sketch") {
        test("is read") {
            val reply = map("width" to number(WIDTH), "depth" to number(DEPTH), "count" to number(1))

            CountMinDecoders.info.decode(reply) shouldBe decoded(info(1))
            CountMinDecoders.info.rejectsAll(map("width" to number(WIDTH)))
        }

        test("is a value") {
            info(1) shouldNotBe info(0)
            info(1) shouldNotBe Any()
            info(1).hashCode() shouldBe info(1).hashCode()
            info(1).toString() shouldBe "CountMinInfo(width=100, depth=5, count=1)"
        }
    }
})
