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

import com.davils.kredis.commands.fixture.blocked
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "zset"
private const val LAST: Long = -1
private const val ONE: Double = 1.0
private const val TWO: Double = 2.0
private const val THREE: Double = 3.0
private const val FOUR: Double = 4.0
private const val HALF: Double = 0.5
private const val RAISED: Double = 4.5
private const val SIZE: Long = 4

private val A: Value = Value.of("a")
private val B: Value = Value.of("b")
private val C: Value = Value.of("c")
private val D: Value = Value.of("d")
private val MISSING: Value = Value.of("missing")
private val MEMBERS: Map<Value, Double> = mapOf(A to ONE, B to TWO, C to THREE, D to FOUR)
private val SHORT = 100.milliseconds

class SortedSetsIntegrationTest : FunSpec({
    context("sorted sets with ranges by score, lex and rank").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("adds members under conditions and reads their scores over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(SortedSets.add(key, MEMBERS)).value() shouldBe SIZE
                    val absent = SortedSets.add(key, mapOf(A to FOUR), AddCondition.IfAbsent)
                    client.execute(absent).value() shouldBe 0L
                    val greater = SortedSets.add(
                        key = key,
                        members = mapOf(A to HALF, B to THREE),
                        condition = AddCondition.IfPresentAndGreater,
                        isCountingChanges = true,
                    )
                    client.execute(greater).value() shouldBe 1L
                    val less = SortedSets.add(key, mapOf(B to TWO, MISSING to ONE), AddCondition.IfPresentAndLess)
                    client.execute(less).value() shouldBe 0L
                    client.execute(SortedSets.score(key, B)).value() shouldBe TWO
                    client.execute(SortedSets.score(key, MISSING)).value() shouldBe null
                    client.execute(SortedSets.scores(key, listOf(A, MISSING))).value() shouldBe listOf(ONE, null)
                    client.execute(SortedSets.increment(key, D, HALF)).value() shouldBe RAISED
                    client.execute(SortedSets.size(key)).value() shouldBe SIZE
                    val counted = SortedSets.count(key, min = ScoreBound.Exclusive(ONE), max = ScoreBound.Highest)
                    client.execute(counted).value() shouldBe SIZE - 1
                    client.execute(SortedSets.rank(key, C)).value() shouldBe 2L
                    client.execute(SortedSets.rank(key, C, isReversed = true)).value() shouldBe 1L
                    client.execute(SortedSets.rank(key, MISSING)).value() shouldBe null
                    client.execute(SortedSets.remove(key, listOf(D, MISSING))).value() shouldBe 1L
                }
            }

            test("reads ranges by rank, score and lex with limits over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(SortedSets.add(key, MEMBERS)).value()
                    val ranked = SortedSets.range(key, Range.ByIndex(start = 0, stop = 1))
                    client.execute(ranked).value() shouldBe listOf(A, B)
                    val reversed = SortedSets.range(key, Range.ByIndex(start = 0, stop = 1), isReversed = true)
                    client.execute(reversed).value() shouldBe listOf(D, C)
                    val scored = Range.ByScore(min = ScoreBound.Inclusive(TWO), max = ScoreBound.Exclusive(FOUR))
                    client.execute(SortedSets.range(key, scored)).value() shouldBe listOf(B, C)
                    client.execute(SortedSets.range(key, scored, isReversed = true)).value() shouldBe listOf(C, B)
                    val limited = Range.ByScore(
                        min = ScoreBound.Lowest,
                        max = ScoreBound.Highest,
                        limit = Limit(offset = 1, count = 2),
                    )
                    client.execute(SortedSets.range(key, limited)).value() shouldBe listOf(B, C)
                    val lex = Range.ByLex(min = LexBound.Exclusive(A), max = LexBound.Inclusive(C))
                    client.execute(SortedSets.range(key, lex)).value() shouldBe listOf(B, C)
                    client.execute(SortedSets.range(key, lex, isReversed = true)).value() shouldBe listOf(C, B)
                    val lexLimited = Range.ByLex(
                        min = LexBound.Lowest,
                        max = LexBound.Highest,
                        limit = Limit(offset = 0, count = 1),
                    )
                    client.execute(SortedSets.range(key, lexLimited, isReversed = true)).value() shouldBe listOf(D)
                    client.execute(SortedSets.range(unique(KEY), lex)).value() shouldBe emptyList()
                }
            }

            test("reads scored ranges as members with their scores over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(SortedSets.add(key, MEMBERS)).value()
                    val everything = SortedSets.rangeWithScores(key, Range.ByIndex(start = 0, stop = LAST))
                    client.execute(everything).value() shouldBe MEMBERS.map { (member, score) -> Scored(member, score) }
                    val scored: ScoredRange = Range.ByScore(
                        min = ScoreBound.Exclusive(ONE),
                        max = ScoreBound.Highest,
                        limit = Limit(offset = 0, count = 2),
                    )
                    val reversed = SortedSets.rangeWithScores(key, scored, isReversed = true)
                    client.execute(reversed).value() shouldBe listOf(Scored(D, FOUR), Scored(C, THREE))
                    val empty = SortedSets.rangeWithScores(unique(KEY), Range.ByIndex(start = 0, stop = LAST))
                    client.execute(empty).value() shouldBe emptyList()
                }
            }

            test("pops the lowest and highest members over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(SortedSets.add(key, MEMBERS)).value()
                    client.execute(SortedSets.popMin(key)).value() shouldBe listOf(Scored(A, ONE))
                    client.execute(SortedSets.popMax(key, count = 2)).value() shouldBe
                        listOf(Scored(D, FOUR), Scored(C, THREE))
                    client.execute(SortedSets.popMax(unique(KEY))).value() shouldBe emptyList()
                    val other = unique(KEY)
                    val keys = listOf(other, key)
                    client.blocked(SortedSets.blockingPopMin(keys, 1.seconds)) shouldBe KeyedScored(key, Scored(B, TWO))
                    client.blocked(SortedSets.blockingPopMax(keys, SHORT)) shouldBe null
                    client.execute(SortedSets.add(other, mapOf(A to ONE, B to TWO))).value()
                    val highest = client.blocked(SortedSets.blockingPopMax(keys, 1.seconds))
                    highest shouldBe KeyedScored(other, Scored(B, TWO))
                }
            }
        }
    }
})
