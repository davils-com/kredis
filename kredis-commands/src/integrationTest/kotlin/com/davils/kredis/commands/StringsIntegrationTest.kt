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
import com.davils.kredis.commands.fixture.textOf
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.commands.key.Keys
import com.davils.kredis.commands.key.TimeToLive
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "string"
private const val FIRST: String = "first"
private const val SECOND: String = "second"
private const val TAIL: String = "-tail"
private const val INCREMENT: Long = 5
private const val DECIMAL_STEP: Double = 1.5
private const val DECIMAL_TOTAL: Double = 6.5
private const val TOLERANCE: Double = 1e-9
private const val RANGE_END: Long = 4
private const val PATCH_OFFSET: Long = 1
private const val PATCHED: String = "fXrst"

private val FIRST_VALUE: Value = Value.of(FIRST)
private val SECOND_VALUE: Value = Value.of(SECOND)

class StringsIntegrationTest : FunSpec({
    context("strings with expiry and conditions").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("sets, reads and deletes values over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Strings.get(key)).value() shouldBe null
                    client.execute(Strings.set(key, FIRST_VALUE)).value() shouldBe true
                    client.execute(Strings.get(key)).value() shouldBe FIRST_VALUE
                    client.execute(Strings.setAndGet(key, SECOND_VALUE)).value() shouldBe FIRST_VALUE
                    client.execute(Strings.getDelete(key)).value() shouldBe SECOND_VALUE
                    client.execute(Strings.get(key)).value() shouldBe null
                }
            }

            test("honours the conditions of a write over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val present = Strings.set(key, SECOND_VALUE, condition = Condition.IfPresent)
                    client.execute(present).value() shouldBe false
                    val absent = Strings.set(key, FIRST_VALUE, condition = Condition.IfAbsent)
                    client.execute(absent).value() shouldBe true
                    client.execute(absent).value() shouldBe false
                    client.execute(present).value() shouldBe true
                    client.execute(Strings.get(key)).value() shouldBe SECOND_VALUE
                    val skipped = Strings.setAndGet(key, FIRST_VALUE, condition = Condition.IfAbsent)
                    client.execute(skipped).value() shouldBe SECOND_VALUE
                    client.execute(Strings.get(key)).value() shouldBe SECOND_VALUE
                }
            }

            test("sets, keeps and removes the expiry of a value over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val at = Expiry.At(Clock.System.now() + 1.minutes)
                    val absent = Strings.set(
                        key = key,
                        value = FIRST_VALUE,
                        lifetime = at,
                        condition = Condition.IfAbsent,
                    )
                    client.execute(absent).value() shouldBe true
                    client.execute(Strings.set(key, FIRST_VALUE, Expiry.In(1.minutes))).value() shouldBe true
                    val living = client.execute(Keys.timeToLive(key)).value()
                    living.shouldBeInstanceOf<TimeToLive.Expiring>().remaining.inWholeSeconds shouldBeInRange
                        1L..1.minutes.inWholeSeconds
                    client.execute(Strings.set(key, SECOND_VALUE, Lifetime.Kept)).value() shouldBe true
                    val kept = client.execute(Keys.timeToLive(key)).value()
                    kept.shouldBeInstanceOf<TimeToLive.Expiring>()
                    client.execute(Strings.getAndPersist(key)).value() shouldBe SECOND_VALUE
                    client.execute(Keys.timeToLive(key)).value() shouldBe TimeToLive.Persistent
                    val later = Clock.System.now() + 1.minutes
                    client.execute(Strings.getAndExpire(key, Expiry.At(later))).value() shouldBe SECOND_VALUE
                    val expiring = client.execute(Keys.timeToLive(key)).value()
                    expiring.shouldBeInstanceOf<TimeToLive.Expiring>()
                    client.execute(Strings.getAndExpire(key, Expiry.In(1.seconds))).value() shouldBe SECOND_VALUE
                    client.execute(Strings.getAndExpire(unique(KEY), Expiry.In(1.seconds))).value() shouldBe null
                }
            }

            test("writes and reads many values at once over $protocol") {
                connected(protocol) { client ->
                    val first = unique(KEY)
                    val second = unique(KEY)
                    val missing = unique(KEY)
                    client.execute(Strings.setManyIfAbsent(mapOf(first to FIRST_VALUE))).value() shouldBe true
                    val both = mapOf(first to SECOND_VALUE, second to SECOND_VALUE)
                    client.execute(Strings.setManyIfAbsent(both)).value() shouldBe false
                    client.execute(Strings.setMany(both)).value()
                    client.execute(Strings.getMany(listOf(first, missing, second))).value() shouldBe
                        listOf(SECOND_VALUE, null, SECOND_VALUE)
                }
            }

            test("counts and edits values in place over $protocol") {
                connected(protocol) { client ->
                    val counter = unique(KEY)
                    client.execute(Strings.increment(counter)).value() shouldBe 1L
                    client.execute(Strings.increment(counter, by = INCREMENT - 1)).value() shouldBe INCREMENT
                    val decimal = client.execute(Strings.incrementDecimal(counter, DECIMAL_STEP)).value()
                    decimal shouldBe (DECIMAL_TOTAL plusOrMinus TOLERANCE)
                    val text = unique(KEY)
                    client.execute(Strings.append(text, FIRST_VALUE)).value() shouldBe FIRST.length.toLong()
                    val appended = client.execute(Strings.append(text, Value.of(TAIL))).value()
                    appended shouldBe (FIRST + TAIL).length.toLong()
                    client.execute(Strings.length(text)).value() shouldBe appended
                    val head = Strings.getRange(text, start = 0, end = RANGE_END)
                    textOf(client.execute(head).value()) shouldBe FIRST
                    client.execute(Strings.setRange(text, PATCH_OFFSET, Value.of("X"))).value() shouldBe appended
                    textOf(client.execute(head).value()) shouldBe PATCHED
                }
            }
        }
    }
})
