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

package com.davils.kredis.cache.internal

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.minutes

class RedisCommandsTest : FunSpec({
    context("the commands of the cache") {
        test("never retry a write with a relative expiry that may have reached the server") {
            val set = RedisCommands.set(Key.of("k"), "v".encodeToByteString(), 1.minutes)

            set.safety shouldBe Safety.Unsafe
            val words = set.words.map(ByteString::decodeToString)
            words shouldBe listOf("SET", "k", "v", "PX", "60000")
        }

        test("retry reads and deletes") {
            RedisCommands.get(Key.of("k")).safety shouldBe Safety.ReadOnly
            RedisCommands.unlink(listOf(Key.of("k"))).safety shouldBe Safety.Idempotent
        }
    }
})
