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
import com.davils.kredis.commands.key.TimeToLive
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private const val KEY: String = "hash"
private const val SET: Long = 1
private const val NO_FIELD: Long = -2
private const val NOT_SET: Long = 0
private const val NO_EXPIRY: Long = -1
private const val STEP: Long = 3
private const val THREE: Long = 3
private const val DECIMAL_STEP: Double = 0.25
private const val DECIMAL_TOTAL: Double = 3.25
private const val TOLERANCE: Double = 1e-9

private val NAME: Value = Value.of("name")
private val AGE: Value = Value.of("age")
private val CITY: Value = Value.of("city")
private val ALICE: Value = Value.of("alice")
private val BOB: Value = Value.of("bob")
private val THIRTY: Value = Value.of("30")

class HashesIntegrationTest : FunSpec({
    context("hashes including the expiry of their fields").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("writes and reads fields over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Hashes.set(key, mapOf(NAME to ALICE, AGE to THIRTY))).value() shouldBe 2L
                    client.execute(Hashes.set(key, mapOf(NAME to BOB))).value() shouldBe 0L
                    client.execute(Hashes.setIfAbsent(key = key, field = NAME, value = ALICE)).value() shouldBe false
                    client.execute(Hashes.setIfAbsent(key = key, field = CITY, value = ALICE)).value() shouldBe true
                    client.execute(Hashes.get(key, NAME)).value() shouldBe BOB
                    client.execute(Hashes.getMany(key, listOf(NAME, Value.of(KEY)))).value() shouldBe listOf(BOB, null)
                    client.execute(Hashes.getAll(key)).value() shouldBe mapOf(NAME to BOB, AGE to THIRTY, CITY to ALICE)
                    client.execute(Hashes.getAll(unique(KEY))).value() shouldBe emptyMap()
                    client.execute(Hashes.fields(key)).value() shouldContainExactlyInAnyOrder listOf(NAME, AGE, CITY)
                    client.execute(Hashes.values(key)).value() shouldContainExactlyInAnyOrder listOf(BOB, THIRTY, ALICE)
                    client.execute(Hashes.length(key)).value() shouldBe THREE
                    client.execute(Hashes.valueLength(key, NAME)).value() shouldBe BOB.bytes.size.toLong()
                    client.execute(Hashes.exists(key, CITY)).value() shouldBe true
                    client.execute(Hashes.delete(key, listOf(CITY, Value.of(KEY)))).value() shouldBe 1L
                    client.execute(Hashes.exists(key, CITY)).value() shouldBe false
                }
            }

            test("counts in fields and picks random ones over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Hashes.increment(key, AGE)).value() shouldBe 1L
                    client.execute(Hashes.increment(key, AGE, by = STEP - 1)).value() shouldBe STEP
                    val decimal = client.execute(Hashes.incrementDecimal(key, AGE, DECIMAL_STEP)).value()
                    decimal shouldBe (DECIMAL_TOTAL plusOrMinus TOLERANCE)
                    client.execute(Hashes.randomFields(key, count = 2)).value() shouldBe listOf(AGE)
                    client.execute(Hashes.randomFields(unique(KEY), count = 2)).value() shouldBe emptyList()
                }
            }

            test("expires and persists single fields over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Hashes.set(key, mapOf(NAME to ALICE, AGE to THIRTY))).value()
                    val fields = listOf(NAME, AGE, CITY)
                    val expired = Hashes.expire(key, listOf(NAME, CITY), Expiry.In(1.minutes))
                    client.execute(expired).value() shouldBe listOf(SET, NO_FIELD)
                    val lives = client.execute(Hashes.timeToLive(key, fields)).value()
                    lives[0].shouldBeInstanceOf<TimeToLive.Expiring>()
                    lives.drop(1) shouldBe listOf(TimeToLive.Persistent, TimeToLive.Missing)
                    val earlier = Hashes.expire(
                        key = key,
                        fields = listOf(NAME, AGE),
                        expiry = Expiry.At(Clock.System.now() + 1.hours),
                        condition = ExpireCondition.IfEarlier,
                    )
                    client.execute(earlier).value() shouldBe listOf(NOT_SET, SET)
                    client.execute(Hashes.persist(key, fields)).value() shouldBe listOf(SET, SET, NO_FIELD)
                    client.execute(Hashes.persist(key, listOf(NAME))).value() shouldBe listOf(NO_EXPIRY)
                    val missing = unique(KEY)
                    val absent = Hashes.expire(missing, listOf(NAME, AGE), Expiry.In(1.minutes))
                    client.execute(absent).value() shouldBe listOf(NO_FIELD, NO_FIELD)
                    client.execute(Hashes.timeToLive(missing, listOf(NAME))).value() shouldBe listOf(TimeToLive.Missing)
                    client.execute(Hashes.persist(missing, listOf(NAME))).value() shouldBe listOf(NO_FIELD)
                }
            }
        }
    }
})
