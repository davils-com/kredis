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

import com.davils.kredis.commands.fixture.blocked
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.commands.fixture.valuesOf
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val KEY: String = "list"
private const val LAST: Long = -1
private const val THREE: Long = 3
private const val FOUR: Long = 4

private val A: Value = Value.of("a")
private val B: Value = Value.of("b")
private val C: Value = Value.of("c")
private val D: Value = Value.of("d")
private val SHORT = 200.milliseconds

class ListsIntegrationTest : FunSpec({
    context("lists including blocking pops with a timeout").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("pushes, reads and edits elements over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Lists.push(key, listOf(B, C), ListEnd.Right)).value() shouldBe 2L
                    client.execute(Lists.push(key, listOf(A), ListEnd.Left)).value() shouldBe THREE
                    client.execute(Lists.range(key, start = 0, stop = LAST)).value() shouldBe listOf(A, B, C)
                    client.execute(Lists.index(key, LAST)).value() shouldBe C
                    client.execute(Lists.index(key, FOUR)).value() shouldBe null
                    client.execute(Lists.set(key, 1, D)).value()
                    client.execute(Lists.insert(key, pivot = D, value = B)).value() shouldBe FOUR
                    val after = Lists.insert(key = key, pivot = D, value = B, isBefore = false)
                    client.execute(after).value() shouldBe FOUR + 1
                    client.execute(Lists.position(key, D)).value() shouldBe 2L
                    client.execute(Lists.position(key, Value.of(KEY))).value() shouldBe null
                    client.execute(Lists.remove(key, B)).value() shouldBe 2L
                    client.execute(Lists.length(key)).value() shouldBe THREE
                    client.execute(Lists.trim(key, start = 1, stop = LAST)).value()
                    client.execute(Lists.range(key, start = 0, stop = LAST)).value() shouldBe listOf(D, C)
                }
            }

            test("pops and moves elements over $protocol") {
                connected(protocol) { client ->
                    val source = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Lists.push(source, valuesOf("a", "b", "c", "d"), ListEnd.Right)).value()
                    client.execute(Lists.pop(source, ListEnd.Left)).value() shouldBe listOf(A)
                    client.execute(Lists.pop(source, ListEnd.Right, count = 2)).value() shouldBe listOf(D, C)
                    val move = Lists.move(source = source, target = target, from = ListEnd.Left, to = ListEnd.Right)
                    client.execute(move).value() shouldBe B
                    client.execute(move).value() shouldBe null
                    client.execute(Lists.pop(source, ListEnd.Left)).value() shouldBe emptyList()
                    client.execute(Lists.range(target, start = 0, stop = LAST)).value() shouldBe listOf(B)
                }
            }

            test("pops from the first list that has elements over $protocol") {
                connected(protocol) { client ->
                    val empty = unique(KEY)
                    val full = unique(KEY)
                    client.execute(Lists.push(full, listOf(A, B), ListEnd.Right)).value()
                    val popped = client.blocked(Lists.blockingPop(listOf(empty, full), ListEnd.Right, 1.seconds))
                    popped shouldBe Popped(full, B)
                    val moved = Lists.blockingMove(
                        source = full,
                        target = empty,
                        from = ListEnd.Left,
                        to = ListEnd.Left,
                        timeout = 1.seconds,
                    )
                    client.blocked(moved) shouldBe A
                    client.execute(Lists.range(empty, start = 0, stop = LAST)).value() shouldBe listOf(A)
                }
            }

            test("gives up a blocking pop after its timeout over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val started = TimeSource.Monotonic.markNow()
                    client.blocked(Lists.blockingPop(listOf(key), ListEnd.Left, SHORT)) shouldBe null
                    started.elapsedNow() shouldBeGreaterThanOrEqualTo SHORT
                    val move = Lists.blockingMove(
                        source = key,
                        target = unique(KEY),
                        from = ListEnd.Right,
                        to = ListEnd.Left,
                        timeout = SHORT,
                    )
                    client.blocked(move) shouldBe null
                }
            }

            test("wakes a blocking pop when another caller pushes over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    coroutineScope {
                        val forever = Lists.blockingPop(listOf(key), ListEnd.Left, Duration.INFINITE)
                        val waiting = async { client.blocked(forever) }
                        delay(SHORT)
                        client.execute(Lists.push(key, listOf(C), ListEnd.Left)).value()
                        waiting.await() shouldBe Popped(key, C)
                    }
                }
            }
        }
    }
})
