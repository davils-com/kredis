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

package com.davils.kredis.probabilistic.digest

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.fixture.KEY
import com.davils.kredis.probabilistic.fixture.OTHER
import com.davils.kredis.probabilistic.fixture.bulk
import com.davils.kredis.probabilistic.fixture.codes
import com.davils.kredis.probabilistic.fixture.list
import com.davils.kredis.probabilistic.fixture.number
import com.davils.kredis.probabilistic.fixture.rejectsAll
import com.davils.kredis.probabilistic.fixture.wordsOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.filter
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll

private const val COMPRESSION: Long = 100
private const val HALF: Double = 0.5
private const val LOW: Double = 0.1
private const val HIGH: Double = 0.9
private const val RANK: Long = 3
private const val TOO_HIGH: Double = 2.0
private const val MERGE: String = "TDIGEST.MERGE"
private const val MOST_VALUES: Int = 8
private const val HEAD_WORDS: Int = 2

private fun info(weight: Double): DigestInfo = DigestInfo(
    compression = COMPRESSION,
    capacity = 1,
    mergedNodes = 1,
    unmergedNodes = 0,
    mergedWeight = 1.0,
    unmergedWeight = weight,
    observations = 1,
    compressions = 1,
)

class DigestTest : FunSpec({
    context("the commands of a t-digest") {
        test("send their arguments in order") {
            mapOf(
                Digest.create(KEY) to listOf("TDIGEST.CREATE", "k"),
                Digest.create(KEY, COMPRESSION) to listOf("TDIGEST.CREATE", "k", "COMPRESSION", "100"),
                Digest.add(KEY, listOf(1.0, HALF)) to listOf("TDIGEST.ADD", "k", "1.0", "0.5"),
                Digest.add(KEY, listOf(Double.POSITIVE_INFINITY)) to listOf("TDIGEST.ADD", "k", "+inf"),
                Digest.merge(KEY, listOf(OTHER)) to listOf(MERGE, "k", "1", "o"),
                Digest.merge(KEY, listOf(OTHER)) {
                    compression = COMPRESSION
                    isOverriding = true
                } to listOf(MERGE, "k", "1", "o", "COMPRESSION", "100", "OVERRIDE"),
                Digest.quantiles(KEY, listOf(HALF)) to listOf("TDIGEST.QUANTILE", "k", "0.5"),
                Digest.cumulative(KEY, listOf(HALF)) to listOf("TDIGEST.CDF", "k", "0.5"),
                Digest.ranks(KEY, listOf(HALF)) to listOf("TDIGEST.RANK", "k", "0.5"),
                Digest.ranks(KEY, listOf(HALF), isReversed = true) to listOf("TDIGEST.REVRANK", "k", "0.5"),
                Digest.valuesAt(KEY, listOf(RANK)) to listOf("TDIGEST.BYRANK", "k", "3"),
                Digest.valuesAt(KEY, listOf(RANK), isReversed = true) to listOf("TDIGEST.BYREVRANK", "k", "3"),
                Digest.trimmedMean(KEY, low = LOW, high = HIGH) to listOf("TDIGEST.TRIMMED_MEAN", "k", "0.1", "0.9"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
            mapOf(
                Digest.reset(KEY) to listOf("TDIGEST.RESET", "k"),
                Digest.min(KEY) to listOf("TDIGEST.MIN", "k"),
                Digest.max(KEY) to listOf("TDIGEST.MAX", "k"),
                Digest.info(KEY) to listOf("TDIGEST.INFO", "k"),
            ).forEach { (command, words) -> wordsOf(command) shouldBe words }
        }
    }

    context("invalid input") {
        test("is reported at once and NaN is never sent") {
            Digest.create(KEY, 0).codes() shouldBe listOf(ViolationCodes.INVALID_SIZE)
            Digest.merge(KEY, emptyList()) { compression = 0 }.codes() shouldBe
                listOf(ViolationCodes.INVALID_ITEMS, ViolationCodes.INVALID_SIZE)
            Digest.add(KEY, listOf(1.0, Double.NaN)).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Digest.quantiles(KEY, listOf(-HALF, TOO_HIGH)).codes() shouldBe
                listOf(ViolationCodes.INVALID_NUMBER, ViolationCodes.INVALID_NUMBER)
            Digest.cumulative(KEY, emptyList()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            Digest.ranks(KEY, listOf(Double.NaN)).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Digest.valuesAt(KEY, listOf(-1)).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Digest.trimmedMean(KEY, low = HIGH, high = LOW).codes() shouldBe listOf(ViolationCodes.MISMATCH)
            Digest.trimmedMean(KEY, low = -LOW, high = TOO_HIGH).codes() shouldBe
                listOf(ViolationCodes.INVALID_NUMBER, ViolationCodes.INVALID_NUMBER)
        }

        test("never throws for any double") {
            checkAll(Arb.list(Arb.double(), 1..MOST_VALUES)) { values ->
                val outcome = Digest.add(KEY, values)
                outcome.isSuccess shouldBe values.none(Double::isNaN)
            }
            checkAll(Arb.list(Arb.double().filter { value -> !value.isNaN() }, 1..MOST_VALUES)) { values ->
                wordsOf(Digest.cumulative(KEY, values)).size shouldBe values.size + HEAD_WORDS
            }
        }

        test("is checked against the most values at the limit and one past it") {
            val values = List(Limits.MAX_ITEMS) { HALF }

            Digest.add(KEY, values).isSuccess shouldBe true
            Digest.add(KEY, values + HALF).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            Digest.valuesAt(KEY, List(Limits.MAX_ITEMS + 1) { RANK }).codes() shouldBe
                listOf(ViolationCodes.INVALID_ITEMS)
        }
    }

    context("the options of a merge") {
        test("never show the keys") {
            val options = DigestMergeOptionsBuilder(listOf(OTHER)).build()

            options.toString() shouldBe
                "DigestMergeOptions(1 sources, compression=none, isOverriding=false)"
        }
    }

    context("the info of a t-digest") {
        test("is read from texts and numbers") {
            val reply = list(
                bulk("Compression"), number(COMPRESSION), bulk("Capacity"), number(1), bulk("Merged nodes"), number(1),
                bulk("Unmerged nodes"), number(0), bulk("Merged weight"), bulk("1"), bulk("Unmerged weight"),
                bulk("nan"), bulk("Observations"), number(1), bulk("Total compressions"), number(1),
            )

            val decoded = DigestDecoders.info.decode(reply)
            val read = decoded.shouldBeInstanceOf<DecodeResult.Decoded<DigestInfo>>().value
            read shouldBe info(Double.NaN)
            read shouldNotBe info(0.0)
            read shouldNotBe Any()
            read.hashCode() shouldBe info(Double.NaN).hashCode()
            info(0.0).toString() shouldBe "DigestInfo(compression=100, capacity=1, mergedNodes=1, unmergedNodes=0, " +
                "mergedWeight=1.0, unmergedWeight=0.0, observations=1, compressions=1)"
            DigestDecoders.info.rejectsAll(list(bulk("Compression"), bulk("much")))
        }
    }
})
