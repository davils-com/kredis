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

package com.davils.kredis.commands.key

import com.davils.kredis.commands.ExpireCondition
import com.davils.kredis.commands.Expiry
import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.TWO
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldBeRefused
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.commands.fixture.status
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.core.command.Safety
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SECOND: String = "1000"
private const val MISSING: Long = -2
private const val PERSISTENT: Long = -1
private const val REPLACE: String = "REPLACE"
private const val RESTORE: String = "RESTORE"
private const val PEXPIREAT: String = "PEXPIREAT"
private const val OBJECT: String = "OBJECT"
private val INSTANT: Instant = Instant.fromEpochMilliseconds(2)

private val types: Map<String, KeyType> = mapOf(
    "none" to KeyType.None,
    "string" to KeyType.String,
    "list" to KeyType.List,
    "set" to KeyType.Set,
    "zset" to KeyType.SortedSet,
    "hash" to KeyType.Hash,
    "stream" to KeyType.Stream,
    "vectorset" to KeyType.Other,
)

class KeysTest : FunSpec({
    context("existence") {
        test("deletes, unlinks, checks and touches keys") {
            val keys = listOf(KEY_A, KEY_B)

            recorded(Keys.delete(keys), integer(2)) shouldBe Recorded(listOf("DEL", A, B), success(2L))
            recorded(Keys.unlink(keys), integer(1)).words shouldBe listOf("UNLINK", A, B)
            recorded(Keys.exists(keys), integer(1)).words shouldBe listOf("EXISTS", A, B)
            recorded(Keys.touch(keys), integer(1)).words shouldBe listOf("TOUCH", A, B)
            Keys.delete(keys).keys shouldBe keys
        }
    }

    context("expiry") {
        test("expires relatively and absolutely under a condition") {
            recorded(Keys.expire(KEY_A, Expiry.In(1.seconds)), integer(1)) shouldBe
                Recorded(listOf("PEXPIRE", A, SECOND), success(true))
            recorded(Keys.expire(KEY_A, Expiry.At(INSTANT), ExpireCondition.IfLater), integer(0)).words shouldBe
                listOf(PEXPIREAT, A, TWO, "GT")
            recorded(Keys.expire(KEY_A, Expiry.At(INSTANT), ExpireCondition.IfEarlier), integer(0)).words shouldBe
                listOf(PEXPIREAT, A, TWO, "LT")
            recorded(Keys.expire(KEY_A, Expiry.At(INSTANT), ExpireCondition.IfExpiring), integer(0)).words shouldBe
                listOf(PEXPIREAT, A, TWO, "XX")
            recorded(Keys.persist(KEY_A), integer(1)).words shouldBe listOf("PERSIST", A)
            Keys.expire(KEY_A, Expiry.In(1.seconds)).safety shouldBe Safety.Unsafe
            Keys.expire(KEY_A, Expiry.At(INSTANT)).safety shouldBe Safety.Idempotent
        }

        test("reads the time to live and the expire time") {
            recorded(Keys.timeToLive(KEY_A), integer(MISSING)).result shouldBe success(TimeToLive.Missing)
            recorded(Keys.timeToLive(KEY_A), integer(PERSISTENT)).result shouldBe success(TimeToLive.Persistent)
            recorded(Keys.timeToLive(KEY_A), integer(1)).result shouldBe success(TimeToLive.Expiring(1.milliseconds))
            recorded(Keys.expireTime(KEY_A), integer(MISSING)).result shouldBe success(ExpireTime.Missing)
            recorded(Keys.expireTime(KEY_A), integer(PERSISTENT)).result shouldBe success(ExpireTime.Persistent)
            recorded(Keys.expireTime(KEY_A), integer(2)).result shouldBe success(ExpireTime.At(INSTANT))
        }

        test("compares times to live and expire times by value") {
            TimeToLive.Expiring(1.milliseconds) shouldEqualOnly TimeToLive.Expiring(1.milliseconds)
            TimeToLive.Expiring(1.milliseconds) shouldDifferFrom listOf(TimeToLive.Missing)
            ExpireTime.At(INSTANT) shouldEqualOnly ExpireTime.At(INSTANT)
            ExpireTime.At(INSTANT) shouldDifferFrom listOf(ExpireTime.At(Instant.fromEpochSeconds(1)))
            TimeToLive.Missing.toString() shouldBe "Missing"
            TimeToLive.Persistent.toString() shouldBe "Persistent"
            ExpireTime.Missing.toString() shouldBe "Missing"
            ExpireTime.Persistent.toString() shouldBe "Persistent"
            TimeToLive.Expiring(1.milliseconds).toString() shouldBe "Expiring(1ms)"
        }
    }

    context("inspection") {
        test("knows the type of a key") {
            types.forEach { (name, type) -> recorded(Keys.type(KEY_A), status(name)).result shouldBe success(type) }
        }

        test("finds random keys, matching keys, encodings and idle times") {
            recorded(Keys.randomKey(), bulk(A)) shouldBe Recorded(listOf("RANDOMKEY"), success(KEY_A))
            recorded(Keys.randomKey(), NIL).result shouldBe success(null)
            recorded(Keys.matching(Pattern.prefix(A)), elements(bulk(A))) shouldBe
                Recorded(listOf("KEYS", "a*"), success(listOf(KEY_A)))
            recorded(Keys.encoding(KEY_A), bulk("listpack")).words shouldBe listOf(OBJECT, "ENCODING", A)
            recorded(Keys.idleTime(KEY_A), NIL) shouldBe Recorded(listOf(OBJECT, "IDLETIME", A), success(null))
        }

        test("refuses a reply of the wrong shape") {
            recorded(Keys.type(KEY_A), integer(1)).shouldBeRefused()
        }
    }

    context("moving") {
        test("renames with and without replacing") {
            recorded(
                Keys.rename(source = KEY_A, target = KEY_B),
            ) shouldBe Recorded(listOf("RENAME", A, B), success(true))
            recorded(Keys.rename(source = KEY_A, target = KEY_B, isReplacing = false), integer(0)) shouldBe
                Recorded(listOf("RENAMENX", A, B), success(false))
        }

        test("copies into another database and replaces") {
            recorded(Keys.copy(source = KEY_A, target = KEY_B), integer(1)).words shouldBe listOf("COPY", A, B)
            recorded(Keys.copy(source = KEY_A, target = KEY_B, database = 1, isReplacing = true), integer(1))
                .words shouldBe listOf("COPY", A, B, "DB", ONE, REPLACE)
        }

        test("dumps and restores") {
            recorded(Keys.dump(KEY_A), bulk(X)).result shouldBe success(VALUE_X)
            recorded(Keys.restore(KEY_A, VALUE_X)).words shouldBe listOf(RESTORE, A, ZERO, X)
            recorded(
                Keys.restore(key = KEY_A, payload = VALUE_X, timeToLive = 1.seconds, isReplacing = true),
            ).words shouldBe
                listOf(RESTORE, A, SECOND, X, REPLACE)
        }
    }
})
