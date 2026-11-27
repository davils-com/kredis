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

import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.TWO
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.VALUE_Y
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.Y
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.decimal
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.entries
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.commands.key.TimeToLive
import com.davils.kredis.core.command.Safety
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SECOND: String = "1000"
private const val FIELDS: String = "FIELDS"
private const val HALF: Double = 0.5
private const val PERSISTENT: Long = -1
private val INSTANT: Instant = Instant.fromEpochMilliseconds(2)

class HashesTest : FunSpec({
    context("writing") {
        test("sets fields, counts and deletes them") {
            recorded(Hashes.set(KEY_A, mapOf(VALUE_X to VALUE_Y)), integer(1)) shouldBe
                Recorded(listOf("HSET", A, X, Y), success(1L))
            recorded(Hashes.setIfAbsent(key = KEY_A, field = VALUE_X, value = VALUE_Y), integer(0)) shouldBe
                Recorded(listOf("HSETNX", A, X, Y), success(false))
            recorded(Hashes.increment(KEY_A, VALUE_X), integer(1)).words shouldBe listOf("HINCRBY", A, X, ONE)
            recorded(Hashes.incrementDecimal(KEY_A, VALUE_X, HALF), decimal(HALF)).result shouldBe success(HALF)
            recorded(Hashes.delete(KEY_A, listOf(VALUE_X)), integer(1)).words shouldBe listOf("HDEL", A, X)
        }
    }

    context("reading") {
        test("gets single, many and all fields") {
            recorded(Hashes.get(KEY_A, VALUE_X), bulk(Y)) shouldBe Recorded(listOf("HGET", A, X), success(VALUE_Y))
            recorded(Hashes.getMany(KEY_A, listOf(VALUE_X, VALUE_Y)), elements(bulk(Y), NIL)).result shouldBe
                success(listOf(VALUE_Y, null))
            recorded(Hashes.getAll(KEY_A), entries(bulk(X) to bulk(Y))).result shouldBe
                success(mapOf(VALUE_X to VALUE_Y))
            recorded(Hashes.exists(KEY_A, VALUE_X), integer(1)).result shouldBe success(true)
        }

        test("lists fields and values and measures them") {
            recorded(Hashes.fields(KEY_A), elements(bulk(X))).result shouldBe success(listOf(VALUE_X))
            recorded(Hashes.values(KEY_A), elements(bulk(Y))).result shouldBe success(listOf(VALUE_Y))
            recorded(Hashes.length(KEY_A), integer(1)).words shouldBe listOf("HLEN", A)
            recorded(Hashes.valueLength(KEY_A, VALUE_X), integer(1)).words shouldBe listOf("HSTRLEN", A, X)
            recorded(Hashes.randomFields(KEY_A, 2), NIL) shouldBe
                Recorded(listOf("HRANDFIELD", A, TWO), success(emptyList()))
            recorded(Hashes.randomFields(KEY_A, 2), elements(bulk(X))).result shouldBe success(listOf(VALUE_X))
        }
    }

    context("field expiry") {
        test("expires, persists and measures fields") {
            recorded(
                Hashes.expire(KEY_A, listOf(VALUE_X), Expiry.In(1.seconds)),
                elements(integer(1)),
            ).words shouldBe listOf("HPEXPIRE", A, SECOND, FIELDS, ONE, X)
            recorded(
                Hashes.expire(
                    key = KEY_A,
                    fields = listOf(VALUE_X),
                    expiry = Expiry.At(INSTANT),
                    condition = ExpireCondition.IfNoExpiry,
                ),
                elements(integer(1)),
            ).words shouldBe listOf("HPEXPIREAT", A, TWO, "NX", FIELDS, ONE, X)
            recorded(Hashes.persist(KEY_A, listOf(VALUE_X)), elements(integer(1))).result shouldBe success(listOf(1L))
            recorded(Hashes.timeToLive(KEY_A, listOf(VALUE_X)), elements(integer(PERSISTENT))).result shouldBe
                success(listOf(TimeToLive.Persistent))
        }

        test("declares only an absolute expiry as idempotent") {
            Hashes.expire(KEY_A, listOf(VALUE_X), Expiry.At(INSTANT)).safety shouldBe Safety.Idempotent
            Hashes.expire(KEY_A, listOf(VALUE_X), Expiry.In(1.seconds)).safety shouldBe Safety.Unsafe
        }
    }
})
