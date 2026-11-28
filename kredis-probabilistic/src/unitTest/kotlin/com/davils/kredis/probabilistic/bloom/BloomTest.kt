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

package com.davils.kredis.probabilistic.bloom

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.probabilistic.FilterChunk
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.fixture.A
import com.davils.kredis.probabilistic.fixture.B
import com.davils.kredis.probabilistic.fixture.KEY
import com.davils.kredis.probabilistic.fixture.built
import com.davils.kredis.probabilistic.fixture.bulk
import com.davils.kredis.probabilistic.fixture.codes
import com.davils.kredis.probabilistic.fixture.decoded
import com.davils.kredis.probabilistic.fixture.list
import com.davils.kredis.probabilistic.fixture.map
import com.davils.kredis.probabilistic.fixture.number
import com.davils.kredis.probabilistic.fixture.rejectsAll
import com.davils.kredis.probabilistic.fixture.values
import com.davils.kredis.probabilistic.fixture.wordsOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.bytestring.encodeToByteString

private const val RATE: Double = 0.01
private const val CAPACITY: Long = 100
private const val EXPANSION: Long = 2
private const val ITERATOR: Long = 7
private const val RESERVE: String = "BF.RESERVE"
private const val INSERT: String = "BF.INSERT"
private const val ITEMS: String = "ITEMS"
private const val NOCREATE: String = "NOCREATE"
private const val TWO_WORDS: String = "CAPACITY 1"
private const val MOST_TEXTS: Int = 8
private const val CAPACITY_FIELD: String = "Capacity"
private const val SIZE_FIELD: String = "Size"
private const val FILTERS_FIELD: String = "Number of filters"
private const val ITEMS_FIELD: String = "Number of items inserted"
private const val EXPANSION_FIELD: String = "Expansion rate"
private const val HIDDEN: String = "never-shown"

private fun info(expansion: Long?): BloomInfo =
    BloomInfo(capacity = CAPACITY, size = 1, filters = 1, items = 1, expansion = expansion)

class BloomTest : FunSpec({
    context("the commands of a Bloom filter") {
        test("send their arguments in order") {
            mapOf(
                Bloom.add(KEY, A) to listOf("BF.ADD", "k", "a"),
                Bloom.contains(KEY, A) to listOf("BF.EXISTS", "k", "a"),
                Bloom.cardinality(KEY) to listOf("BF.CARD", "k"),
                Bloom.info(KEY) to listOf("BF.INFO", "k"),
                Bloom.dump(KEY) to listOf("BF.SCANDUMP", "k", "0"),
                Bloom.load(KEY, FilterChunk(ITERATOR, "x".encodeToByteString())) to
                    listOf("BF.LOADCHUNK", "k", "7", "x"),
            ).forEach { (command, words) -> wordsOf(command) shouldBe words }
            mapOf(
                Bloom.reserve(KEY, RATE, CAPACITY) to listOf(RESERVE, "k", "0.01", "100"),
                Bloom.reserve(KEY, RATE, CAPACITY) { expansion = EXPANSION } to
                    listOf(RESERVE, "k", "0.01", "100", "EXPANSION", "2"),
                Bloom.reserve(KEY, RATE, CAPACITY) { isNonScaling = true } to
                    listOf(RESERVE, "k", "0.01", "100", "NONSCALING"),
                Bloom.addMany(KEY, listOf(A, B)) to listOf("BF.MADD", "k", "a", "b"),
                Bloom.containsMany(KEY, listOf(A, B)) to listOf("BF.MEXISTS", "k", "a", "b"),
                Bloom.insert(KEY, listOf(A)) to listOf(INSERT, "k", ITEMS, "a"),
                Bloom.insert(KEY, listOf(A)) {
                    capacity = CAPACITY
                    errorRate = RATE
                    expansion = EXPANSION
                } to listOf(INSERT, "k", "CAPACITY", "100", "ERROR", "0.01", "EXPANSION", "2", ITEMS, "a"),
                Bloom.insert(KEY, listOf(A)) {
                    isCreating = false
                    isNonScaling = true
                } to listOf(INSERT, "k", NOCREATE, "NONSCALING", ITEMS, "a"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
        }

        test("decode the replies of the server") {
            val replies = mapOf("BF.MADD" to list(number(1), number(0)), "BF.ADD" to Reply.Bool(true))
            val fake = FakeCommands { command -> replies[command.name] ?: FakeCommands.OK }

            fake.execute(Bloom.add(KEY, A)) shouldBe Outcome.Success(true)
            fake.execute(Bloom.addMany(KEY, listOf(A, B)).built()) shouldBe Outcome.Success(listOf(true, false))
            fake.execute(Bloom.reserve(KEY, RATE, CAPACITY).built()) shouldBe Outcome.Success(Unit)
        }
    }

    context("invalid input") {
        test("is reported at once and never builds a command") {
            val reserve = Bloom.reserve(KEY, 0.0, 0) {
                expansion = 0
                isNonScaling = true
            }
            val insert = Bloom.insert(KEY, emptyList()) {
                capacity = 0
                errorRate = 1.0
                expansion = EXPANSION
                isNonScaling = true
                isCreating = false
            }
            val uncreated = Bloom.insert(KEY, listOf(A)) {
                errorRate = RATE
                isCreating = false
            }

            reserve.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_RATE,
                ViolationCodes.INVALID_SIZE,
                ViolationCodes.INVALID_SIZE,
                ViolationCodes.MISMATCH,
            )
            insert.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_ITEMS,
                ViolationCodes.INVALID_SIZE,
                ViolationCodes.INVALID_RATE,
                ViolationCodes.MISMATCH,
                ViolationCodes.MISMATCH,
            )
            uncreated.codes() shouldBe listOf(ViolationCodes.MISMATCH)
            Bloom.reserve(KEY, 1.0, CAPACITY).codes() shouldBe listOf(ViolationCodes.INVALID_RATE)
            Bloom.reserve(KEY, Double.NaN, CAPACITY).codes() shouldBe listOf(ViolationCodes.INVALID_RATE)
            Bloom.addMany(KEY, emptyList()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            Bloom.containsMany(KEY, emptyList()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
        }

        test("is checked against the most items at the limit and one past it") {
            val command = Bloom.addMany(KEY, values(Limits.MAX_ITEMS)).built()

            command.arguments.size shouldBe Limits.MAX_ITEMS + 1
            Bloom.addMany(KEY, values(Limits.MAX_ITEMS + 1)).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            Bloom.insert(KEY, values(Limits.MAX_ITEMS)).isSuccess shouldBe true
            Bloom.insert(KEY, values(Limits.MAX_ITEMS + 1)).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            Bloom.containsMany(KEY, values(Limits.MAX_ITEMS + 1)).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
        }
    }

    context("an item that looks like a keyword") {
        test("stays one argument after ITEMS and never changes the command") {
            val items = listOf(Value.of(NOCREATE), Value.of(TWO_WORDS), Value.of(ITEMS))

            wordsOf(Bloom.insert(KEY, items)) shouldBe listOf(INSERT, "k", ITEMS, NOCREATE, TWO_WORDS, ITEMS)
        }

        test("never changes the structure, whatever its text") {
            checkAll(Arb.list(Arb.string(), 1..MOST_TEXTS)) { texts ->
                val items = texts.map(Value::of)
                wordsOf(Bloom.insert(KEY, items)) shouldBe listOf(INSERT, "k", ITEMS) + texts
            }
        }
    }

    context("the options") {
        test("are frozen once they are built and never show the items") {
            val builder = BloomInsertOptionsBuilder(listOf(Value.of(HIDDEN)))
            val options = builder.build()
            val reserve = BloomReserveOptionsBuilder(RATE, CAPACITY).build()

            options.toString() shouldNotContain HIDDEN
            options.items shouldBe listOf(Value.of(HIDDEN))
            shouldThrow<IllegalStateException> { builder.capacity = CAPACITY }
            reserve.toString() shouldBe
                "BloomReserveOptions(errorRate=0.01, capacity=100, expansion=none, isNonScaling=false)"
        }
    }

    context("the info of a Bloom filter") {
        test("is read from RESP2 lists and RESP3 maps") {
            val flat = list(
                bulk(CAPACITY_FIELD), number(CAPACITY), bulk(SIZE_FIELD), number(1), bulk(FILTERS_FIELD), number(1),
                bulk(ITEMS_FIELD), number(1), bulk(EXPANSION_FIELD), number(EXPANSION),
            )
            val mapped = map(
                CAPACITY_FIELD to number(CAPACITY),
                SIZE_FIELD to number(1),
                FILTERS_FIELD to number(1),
                ITEMS_FIELD to number(1),
                EXPANSION_FIELD to Reply.Nil,
            )

            BloomDecoders.info.decode(flat) shouldBe decoded(info(EXPANSION))
            BloomDecoders.info.decode(mapped) shouldBe decoded(info(null))
        }

        test("is rejected when it is incomplete") {
            BloomDecoders.info.rejectsAll(number(1), map(CAPACITY_FIELD to number(CAPACITY)))
        }

        test("is a value") {
            info(EXPANSION) shouldBe info(EXPANSION)
            info(EXPANSION) shouldNotBe info(null)
            info(EXPANSION) shouldNotBe Any()
            info(EXPANSION).hashCode() shouldBe info(EXPANSION).hashCode()
            info(null).toString() shouldBe "BloomInfo(capacity=100, size=1, filters=1, items=1, expansion=none)"
        }
    }
})
