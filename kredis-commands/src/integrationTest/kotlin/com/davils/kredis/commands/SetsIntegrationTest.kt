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

package com.davils.kredis.commands

import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.commands.fixture.valuesOf
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe

private const val KEY: String = "set"
private const val THREE: Long = 3
private const val FOUR: Long = 4

private val A: Value = Value.of("a")
private val B: Value = Value.of("b")
private val C: Value = Value.of("c")
private val D: Value = Value.of("d")

class SetsIntegrationTest : FunSpec({
    context("sets").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("adds, checks and removes members over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Sets.add(key, listOf(A, B, C, A))).value() shouldBe THREE
                    client.execute(Sets.members(key)).value() shouldContainExactlyInAnyOrder listOf(A, B, C)
                    client.execute(Sets.members(unique(KEY))).value() shouldBe emptyList()
                    client.execute(Sets.isMember(key, A)).value() shouldBe true
                    client.execute(Sets.isMember(key, D)).value() shouldBe false
                    client.execute(Sets.areMembers(key, listOf(A, D))).value() shouldBe listOf(true, false)
                    client.execute(Sets.size(key)).value() shouldBe THREE
                    client.execute(Sets.remove(key, listOf(C, D))).value() shouldBe 1L
                    client.execute(Sets.size(key)).value() shouldBe 2L
                }
            }

            test("pops, samples and moves members over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Sets.add(key, listOf(A, B, C))).value()
                    val sampled = client.execute(Sets.random(key, count = 2)).value()
                    sampled shouldHaveSize 2
                    sampled.forEach { member -> member shouldBeIn listOf(A, B, C) }
                    val popped = client.execute(Sets.pop(key)).value()
                    popped shouldHaveSize 1
                    val left = listOf(A, B, C) - popped.toSet()
                    client.execute(Sets.move(key, target, left[0])).value() shouldBe true
                    client.execute(Sets.move(key, target, left[0])).value() shouldBe false
                    client.execute(Sets.members(target)).value() shouldBe listOf(left[0])
                    client.execute(Sets.pop(unique(KEY), count = 2)).value() shouldBe emptyList()
                    client.execute(Sets.random(unique(KEY), count = 2)).value() shouldBe emptyList()
                }
            }

            test("combines sets and stores the results over $protocol") {
                connected(protocol) { client ->
                    val first = unique(KEY)
                    val second = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Sets.add(first, valuesOf("a", "b", "c"))).value()
                    client.execute(Sets.add(second, valuesOf("b", "c", "d"))).value()
                    val both = listOf(first, second)
                    client.execute(Sets.intersect(both)).value() shouldContainExactlyInAnyOrder listOf(B, C)
                    client.execute(Sets.union(both)).value() shouldContainExactlyInAnyOrder listOf(A, B, C, D)
                    client.execute(Sets.difference(both)).value() shouldBe listOf(A)
                    client.execute(Sets.intersectionSize(both)).value() shouldBe 2L
                    client.execute(Sets.intersectionSize(both, limit = 1)).value() shouldBe 1L
                    client.execute(Sets.intersectInto(target, both)).value() shouldBe 2L
                    client.execute(Sets.unionInto(target, both)).value() shouldBe FOUR
                    client.execute(Sets.differenceInto(target, both)).value() shouldBe 1L
                    client.execute(Sets.members(target)).value() shouldBe listOf(A)
                }
            }
        }
    }
})
