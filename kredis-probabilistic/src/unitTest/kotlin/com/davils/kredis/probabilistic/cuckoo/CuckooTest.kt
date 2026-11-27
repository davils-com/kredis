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

package com.davils.kredis.probabilistic.cuckoo

import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.probabilistic.FilterChunk
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.fixture.A
import com.davils.kredis.probabilistic.fixture.B
import com.davils.kredis.probabilistic.fixture.KEY
import com.davils.kredis.probabilistic.fixture.built
import com.davils.kredis.probabilistic.fixture.bulk
import com.davils.kredis.probabilistic.fixture.codes
import com.davils.kredis.probabilistic.fixture.decimal
import com.davils.kredis.probabilistic.fixture.decoded
import com.davils.kredis.probabilistic.fixture.list
import com.davils.kredis.probabilistic.fixture.map
import com.davils.kredis.probabilistic.fixture.number
import com.davils.kredis.probabilistic.fixture.rejectsAll
import com.davils.kredis.probabilistic.fixture.values
import com.davils.kredis.probabilistic.fixture.wordsOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.encodeToByteString

private const val CAPACITY: Long = 100
private const val BUCKET: Long = 4
private const val ITERATIONS: Long = 20
private const val EXPANSION: Long = 2
private const val ITERATOR: Long = 7
private const val FULL: Long = -1
private const val UNKNOWN: Long = 2
private const val ITEMS: String = "ITEMS"
private const val INSERT: String = "CF.INSERT"
private const val NOCREATE: String = "NOCREATE"
private const val ALL_SIZES: Int = 4
private const val TUNED_SIZES: Int = 3
private const val INSERT_WORDS: Int = 3
private const val RESERVE: String = "CF.RESERVE"
private const val SECRET: String = "never-shown"

private fun info(deleted: Long): CuckooInfo = CuckooInfo(
    size = 1,
    buckets = 2,
    filters = 1,
    items = 1,
    deleted = deleted,
    bucketSize = 2,
    expansion = 1,
    maxIterations = ITERATIONS,
)

class CuckooTest : FunSpec({
    context("the commands of a cuckoo filter") {
        test("send their arguments in order") {
            mapOf(
                Cuckoo.add(KEY, A) to listOf("CF.ADD", "k", "a"),
                Cuckoo.addIfAbsent(KEY, A) to listOf("CF.ADDNX", "k", "a"),
                Cuckoo.contains(KEY, A) to listOf("CF.EXISTS", "k", "a"),
                Cuckoo.count(KEY, A) to listOf("CF.COUNT", "k", "a"),
                Cuckoo.delete(KEY, A) to listOf("CF.DEL", "k", "a"),
                Cuckoo.info(KEY) to listOf("CF.INFO", "k"),
                Cuckoo.dump(KEY) to listOf("CF.SCANDUMP", "k", "0"),
                Cuckoo.load(KEY, FilterChunk(ITERATOR, "x".encodeToByteString())) to
                    listOf("CF.LOADCHUNK", "k", "7", "x"),
            ).forEach { (command, words) -> wordsOf(command) shouldBe words }
            mapOf(
                Cuckoo.reserve(KEY, CAPACITY) to listOf(RESERVE, "k", "100"),
                Cuckoo.reserve(KEY, CAPACITY) {
                    bucketSize = BUCKET
                    maxIterations = ITERATIONS
                    expansion = EXPANSION
                } to listOf(RESERVE, "k", "100", "BUCKETSIZE", "4", "MAXITERATIONS", "20", "EXPANSION", "2"),
                Cuckoo.insert(KEY, listOf(A)) to listOf(INSERT, "k", ITEMS, "a"),
                Cuckoo.insertIfAbsent(KEY, listOf(A)) { capacity = CAPACITY } to
                    listOf("CF.INSERTNX", "k", "CAPACITY", "100", ITEMS, "a"),
                Cuckoo.insert(KEY, listOf(A)) { isCreating = false } to listOf(INSERT, "k", NOCREATE, ITEMS, "a"),
                Cuckoo.containsMany(KEY, listOf(A, B)) to listOf("CF.MEXISTS", "k", "a", "b"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
        }

        test("declare what running them twice does") {
            Cuckoo.add(KEY, A).safety shouldBe Safety.Unsafe
            Cuckoo.addIfAbsent(KEY, A).safety shouldBe Safety.Idempotent
            Cuckoo.delete(KEY, A).safety shouldBe Safety.Unsafe
            Cuckoo.contains(KEY, A).safety shouldBe Safety.ReadOnly
        }
    }

    context("invalid input") {
        test("is reported at once") {
            val reserve = Cuckoo.reserve(KEY, 0) {
                bucketSize = 0
                maxIterations = 0
                expansion = -1
            }
            val insert = Cuckoo.insert(KEY, emptyList()) {
                capacity = CAPACITY
                isCreating = false
            }

            reserve.codes() shouldBe List(ALL_SIZES) { ViolationCodes.INVALID_SIZE }
            insert.codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS, ViolationCodes.MISMATCH)
            Cuckoo.containsMany(KEY, emptyList()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
        }

        test("is checked against the limits at the limit and one past it") {
            val atLimits = Cuckoo.reserve(KEY, CAPACITY) {
                bucketSize = Limits.MAX_BUCKET_SIZE
                maxIterations = Limits.MAX_ITERATIONS
                expansion = Limits.MAX_CUCKOO_EXPANSION
            }
            val pastLimits = Cuckoo.reserve(KEY, CAPACITY) {
                bucketSize = Limits.MAX_BUCKET_SIZE + 1
                maxIterations = Limits.MAX_ITERATIONS + 1
                expansion = Limits.MAX_CUCKOO_EXPANSION + 1
            }

            atLimits.isSuccess shouldBe true
            pastLimits.codes() shouldBe List(TUNED_SIZES) { ViolationCodes.INVALID_SIZE }
            Cuckoo.insertIfAbsent(KEY, values(Limits.MAX_ITEMS)).isSuccess shouldBe true
            Cuckoo.insertIfAbsent(KEY, values(Limits.MAX_ITEMS + 1)).codes() shouldBe
                listOf(ViolationCodes.INVALID_ITEMS)
        }
    }

    context("an item that looks like a keyword") {
        test("stays one argument after ITEMS") {
            wordsOf(Cuckoo.insert(KEY, listOf(Value.of(NOCREATE)))) shouldBe listOf(INSERT, "k", ITEMS, NOCREATE)
        }
    }

    context("the options") {
        test("never show the items") {
            val options = CuckooInsertOptionsBuilder(listOf(Value.of(SECRET))).build()
            val reserve = CuckooReserveOptionsBuilder(CAPACITY).build()
            val command = Cuckoo.insert(KEY, listOf(A)).built()

            options.toString() shouldNotContain SECRET
            options.items.size shouldBe 1
            reserve.toString() shouldBe
                "CuckooReserveOptions(capacity=100, bucketSize=none, maxIterations=none, expansion=none)"
            command.arguments.size shouldBe INSERT_WORDS
        }
    }

    context("insertions") {
        test("tell added, present and full items apart") {
            CuckooDecoders.insertions.decode(list(number(1), number(0), number(FULL))) shouldBe decoded(
                listOf(CuckooInsertion.Added, CuckooInsertion.Present, CuckooInsertion.Full),
            )
            CuckooDecoders.insertions.rejectsAll(number(1), list(number(UNKNOWN)), list(bulk("1")))
        }
    }

    context("the info of a cuckoo filter") {
        test("is read with every number") {
            val reply = map(
                "Size" to number(1),
                "Number of buckets" to number(2),
                "Number of filters" to number(1),
                "Number of items inserted" to number(1),
                "Number of items deleted" to number(0),
                "Bucket size" to number(2),
                "Expansion rate" to decimal(1.0),
                "Max iterations" to number(ITERATIONS),
            )

            CuckooDecoders.info.decode(reply) shouldBe decoded(info(0))
            CuckooDecoders.info.rejectsAll(map("Size" to number(1)))
        }

        test("is a value") {
            info(0) shouldBe info(0)
            info(0) shouldNotBe info(1)
            info(0) shouldNotBe Any()
            info(0).hashCode() shouldBe info(0).hashCode()
            info(0).toString() shouldBe "CuckooInfo(size=1, buckets=2, filters=1, items=1, deleted=0, bucketSize=2, " +
                "expansion=1, maxIterations=20)"
        }
    }
})
