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

package com.davils.kredis.probabilistic.topk

import com.davils.kredis.core.command.Value
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.fixture.A
import com.davils.kredis.probabilistic.fixture.B
import com.davils.kredis.probabilistic.fixture.KEY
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

private const val TOP: Long = 2
private const val WIDTH: Long = 50
private const val DEPTH: Long = 4
private const val DECAY: Double = 0.9
private const val SIX: Long = 6
private const val TOO_HIGH: Double = 1.5
private const val HIDDEN: String = "never-shown"

class TopKTest : FunSpec({
    context("the commands of a top-k") {
        test("send their arguments in order") {
            mapOf(
                TopK.reserve(KEY, TOP) to listOf("TOPK.RESERVE", "k", "2"),
                TopK.reserve(KEY, TOP) { shape(width = WIDTH, depth = DEPTH, decay = DECAY) } to
                    listOf("TOPK.RESERVE", "k", "2", "50", "4", "0.9"),
                TopK.add(KEY, listOf(A, B)) to listOf("TOPK.ADD", "k", "a", "b"),
                TopK.increment(KEY, mapOf(A to TOP)) to listOf("TOPK.INCRBY", "k", "a", "2"),
                TopK.contains(KEY, listOf(A)) to listOf("TOPK.QUERY", "k", "a"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
            wordsOf(TopK.items(KEY)) shouldBe listOf("TOPK.LIST", "k", "WITHCOUNT")
            wordsOf(TopK.info(KEY)) shouldBe listOf("TOPK.INFO", "k")
        }
    }

    context("invalid input") {
        test("is reported at once") {
            TopK.reserve(KEY, 0) { shape(width = 0, depth = 0, decay = 0.0) }.codes() shouldBe listOf(
                ViolationCodes.INVALID_SIZE,
                ViolationCodes.INVALID_SIZE,
                ViolationCodes.INVALID_SIZE,
                ViolationCodes.INVALID_RATE,
            )
            TopK.reserve(KEY, TOP) { shape(width = WIDTH, depth = DEPTH, decay = 1.0) }.isSuccess shouldBe true
            TopK
                .reserve(
                    KEY,
                    TOP,
                ) { shape(width = WIDTH, depth = DEPTH, decay = TOO_HIGH) }
                .codes() shouldBe listOf(ViolationCodes.INVALID_RATE)
            TopK.reserve(KEY, TOP) { shape(width = WIDTH, depth = DEPTH, decay = Double.NaN) }.codes() shouldBe
                listOf(ViolationCodes.INVALID_RATE)
            TopK.add(KEY, emptyList()).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
            TopK.increment(KEY, mapOf(A to -1)).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
        }

        test("is checked against the most items at the limit and one past it") {
            TopK.contains(KEY, values(Limits.MAX_ITEMS)).isSuccess shouldBe true
            TopK.contains(KEY, values(Limits.MAX_ITEMS + 1)).codes() shouldBe listOf(ViolationCodes.INVALID_ITEMS)
        }
    }

    context("the options") {
        test("describe the shape") {
            val builder = TopKReserveOptionsBuilder(TOP)
            builder.shape(width = WIDTH, depth = DEPTH, decay = DECAY)

            val bare = TopKReserveOptionsBuilder(TOP).build()

            builder.build().toString() shouldBe "TopKReserveOptions(k=2, width=50, depth=4, decay=0.9)"
            bare.toString() shouldBe
                "TopKReserveOptions(k=2, width=none, depth=none, decay=none)"
        }
    }

    context("the items of a top-k") {
        test("are read with their counts") {
            TopKDecoders.items.decode(list(bulk("a"), number(SIX))) shouldBe decoded(listOf(TopKItem(A, SIX)))
            TopKDecoders.items.rejectsAll(
                number(1),
                list(bulk("a")),
                list(number(1), number(1)),
                list(bulk("a"), bulk("1")),
            )
        }

        test("never show the item") {
            val item = TopKItem(Value.of(HIDDEN), SIX)

            item.toString() shouldNotContain HIDDEN
            item shouldNotBe TopKItem(A, SIX)
            item shouldNotBe Any()
            item.hashCode() shouldBe TopKItem(Value.of(HIDDEN), SIX).hashCode()
        }
    }

    context("the info of a top-k") {
        test("is read") {
            val reply = map(
                "k" to number(TOP),
                "width" to number(WIDTH),
                "depth" to number(DEPTH),
                "decay" to decimal(DECAY),
            )
            val info = TopKInfo(k = TOP, width = WIDTH, depth = DEPTH, decay = DECAY)

            TopKDecoders.info.decode(reply) shouldBe decoded(info)
            TopKDecoders.info.rejectsAll(map("k" to number(TOP), "width" to number(WIDTH), "depth" to number(DEPTH)))
            info.hashCode() shouldBe TopKInfo(k = TOP, width = WIDTH, depth = DEPTH, decay = DECAY).hashCode()
            info shouldNotBe Any()
            info.toString() shouldBe "TopKInfo(k=2, width=50, depth=4, decay=0.9)"
        }
    }
})
