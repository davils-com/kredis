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

package com.davils.kredis.commands.list

import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.SECRET_KEY
import com.davils.kredis.commands.fixture.SECRET_VALUE
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.VALUE_Y
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.Y
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldBeRefused
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.core.command.Safety
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val LEFT: String = "LEFT"
private const val RIGHT: String = "RIGHT"
private const val MINUS_ONE: String = "-1"
private const val HUNDRED: Long = 100
private const val SPAN: Long = 8

private fun trimmed(values: List<Int>, start: Long, stop: Long): List<Int> {
    val size = values.size.toLong()
    val first = (start.takeIf { index -> index >= 0 } ?: size + start).coerceAtLeast(0)
    val last = (stop.takeIf { index -> index >= 0 } ?: size + stop).coerceAtMost(size - 1)
    if (first > last) return emptyList()
    return values.subList(fromIndex = first.toInt(), toIndex = last.toInt() + 1)
}

class ListsTest : FunSpec({
    context("pushing and popping") {
        test("pushes and pops at both ends") {
            recorded(Lists.push(KEY_A, listOf(VALUE_X), ListEnd.Left), integer(1)) shouldBe
                Recorded(listOf("LPUSH", A, X), success(1L))
            recorded(Lists.push(KEY_A, listOf(VALUE_X), ListEnd.Right), integer(1)).words shouldBe
                listOf("RPUSH", A, X)
            recorded(Lists.pop(KEY_A, ListEnd.Left), elements(bulk(X))) shouldBe
                Recorded(listOf("LPOP", A, ONE), success(listOf(VALUE_X)))
            recorded(
                Lists.pop(KEY_A, ListEnd.Right),
                NIL,
            ) shouldBe Recorded(listOf("RPOP", A, ONE), success(emptyList()))
        }

        test("blocks until a value arrives or forever") {
            val popped = recorded(
                Lists.blockingPop(listOf(KEY_A), ListEnd.Left, 1.milliseconds),
                elements(bulk(A), bulk(X)),
            )
            popped shouldBe Recorded(listOf("BLPOP", A, "0.001"), success(Popped(KEY_A, VALUE_X)))
            recorded(Lists.blockingPop(listOf(KEY_A), ListEnd.Right, Duration.INFINITE), NIL) shouldBe
                Recorded(listOf("BRPOP", A, ZERO), success(null))
            recorded(
                Lists.blockingMove(
                    source = KEY_A,
                    target = KEY_B,
                    from = ListEnd.Left,
                    to = ListEnd.Right,
                    timeout = Duration.INFINITE,
                ),
                bulk(X),
            ).words shouldBe listOf("BLMOVE", A, B, LEFT, RIGHT, ZERO)
        }

        test("tells the client how long the server blocks") {
            Lists.blockingPop(listOf(KEY_A), ListEnd.Left, 1.milliseconds).timeout shouldBe 1.milliseconds
            Lists.blockingPop(listOf(KEY_A), ListEnd.Left, Duration.INFINITE).timeout shouldBe null
        }

        test("refuses a pop that is no key and value") {
            val timeout = Duration.INFINITE

            recorded(Lists.blockingPop(listOf(KEY_A), ListEnd.Left, timeout), elements(bulk(A))).shouldBeRefused()
            recorded(Lists.blockingPop(listOf(KEY_A), ListEnd.Left, timeout), elements(integer(1), bulk(X)))
                .shouldBeRefused()
            recorded(Lists.blockingPop(listOf(KEY_A), ListEnd.Left, timeout), elements(bulk(A), integer(1)))
                .shouldBeRefused()
        }
    }

    context("reading and editing") {
        test("reads ranges, indices, lengths and positions") {
            recorded(
                Lists.range(key = KEY_A, start = 0, stop = -1),
                elements(bulk(X)),
            ).words shouldBe listOf("LRANGE", A, ZERO, MINUS_ONE)
            recorded(Lists.index(KEY_A, 1), NIL).result shouldBe success(null)
            recorded(Lists.length(KEY_A), integer(1)).result shouldBe success(1L)
            recorded(Lists.position(KEY_A, VALUE_X), integer(1)).words shouldBe listOf("LPOS", A, X)
        }

        test("sets, inserts, removes, trims and moves values") {
            recorded(Lists.set(KEY_A, 1, VALUE_X)).words shouldBe listOf("LSET", A, ONE, X)
            recorded(Lists.insert(key = KEY_A, pivot = VALUE_X, value = VALUE_Y), integer(1)).words shouldBe
                listOf("LINSERT", A, "BEFORE", X, Y)
            recorded(Lists.insert(key = KEY_A, pivot = VALUE_X, value = VALUE_Y, isBefore = false), integer(1))
                .words shouldBe listOf("LINSERT", A, "AFTER", X, Y)
            recorded(Lists.remove(KEY_A, VALUE_X), integer(1)).words shouldBe listOf("LREM", A, ZERO, X)
            recorded(Lists.trim(key = KEY_A, start = 0, stop = 1)).words shouldBe listOf("LTRIM", A, ZERO, ONE)
            recorded(Lists.move(source = KEY_A, target = KEY_B, from = ListEnd.Right, to = ListEnd.Left), bulk(X))
                .words shouldBe listOf("LMOVE", A, B, RIGHT, LEFT)
        }
    }

    context("the retry safety of a trim") {
        test("lets a trim be retried only when trimming again removes nothing more") {
            listOf(0L to -1L, 0L to 0L, 0L to HUNDRED, -HUNDRED to -1L).forEach { (start, stop) ->
                Lists.trim(KEY_A, start = start, stop = stop).safety shouldBe Safety.Idempotent
            }
            val unsafe = listOf(HUNDRED to -1L, 1L to -1L, 0L to -2L, 1L to HUNDRED, -HUNDRED to -2L, -1L to 0L)
            unsafe.forEach { (start, stop) ->
                Lists.trim(KEY_A, start = start, stop = stop).safety shouldBe Safety.Unsafe
            }
        }

        test("classifies every range as trimming again would act") {
            checkAll(
                genA = Arb.long(-SPAN..SPAN),
                genB = Arb.long(-SPAN..SPAN),
                genC = Arb.int(0..SPAN.toInt()),
            ) { start, stop, size ->
                val once = trimmed(values = List(size) { it }, start = start, stop = stop)
                val twice = trimmed(values = once, start = start, stop = stop)
                val isIdempotent = Lists.trim(KEY_A, start = start, stop = stop).safety == Safety.Idempotent
                (!isIdempotent || twice == once) shouldBe true
            }
        }
    }

    context("a popped value") {
        test("compares its key and value and never shows them") {
            Popped(SECRET_KEY, SECRET_VALUE) shouldEqualOnly Popped(SECRET_KEY, SECRET_VALUE)
            Popped(SECRET_KEY, SECRET_VALUE) shouldDifferFrom listOf(
                Popped(KEY_A, SECRET_VALUE),
                Popped(SECRET_KEY, VALUE_X),
            )
        }
    }
})
