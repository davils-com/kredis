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

package com.davils.kredis.cache

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cache.fixture.PROFILES
import com.davils.kredis.cache.fixture.Profile
import com.davils.kredis.cache.fixture.cacheOf
import com.davils.kredis.cache.internal.NearBackend
import com.davils.kredis.cache.internal.RedisBackend
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.tracking.Invalidation
import com.davils.kredis.fixture.fake.FakeCommands
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.minutes

private val ALICE: Profile = Profile(name = "alice", age = 1)
private const val THIRD: Int = 3
private const val STORED: String = """{"name":"alice","age":1}"""

@OptIn(ExperimentalCoroutinesApi::class)
class NearCacheTest : FunSpec({
    context("the near cache").config(coroutineTestScope = true) {
        test("serves repeated reads from memory until the server reports a change") {
            val fake = FakeCommands { Reply.Bulk(STORED.encodeToByteString()) }
            val invalidations = MutableSharedFlow<Invalidation>()
            val configuration = run {
                val builder = CacheBuilder()
                builder.isTracked = true
                builder.nearCache { isEnabled = true }
                builder.build()
            }
            val remote = RedisBackend(fake)
            val near = NearBackend(
                remote = remote,
                configuration = configuration,
                invalidations = invalidations,
                scope = backgroundScope,
            )
            val cache = cacheOf(near)
            testScheduler.runCurrent()
            val key = PROFILES.key("1")
            cache.get(key) shouldBe Outcome.Success(ALICE)
            cache.get(key) shouldBe Outcome.Success(ALICE)
            fake.commands.size shouldBe 1
            invalidations.emit(Invalidation.Changed(listOf(remote.keyOf("test:root:profiles:1"))))
            testScheduler.runCurrent()
            cache.get(key) shouldBe Outcome.Success(ALICE)
            fake.commands.size shouldBe 2
            invalidations.emit(Invalidation.Everything)
            testScheduler.runCurrent()
            cache.get(key)
            fake.commands.size shouldBe THIRD
            cache.put(key, ALICE, 1.minutes)
            cache.get(key)
            cache.invalidate(key)
            cache.get(key)
            cache.invalidateAll(PROFILES)
            invalidations.emit(Invalidation.Changed(listOf(Key.of("unrelated"))))
            near.kind shouldBe "redis+near"
        }

        test("asks the server again for a value it does not have") {
            val fake = FakeCommands { Reply.Nil }
            val configuration = run {
                val builder = CacheBuilder()
                builder.isTracked = true
                builder.nearCache { isEnabled = true }
                builder.build()
            }
            val near = NearBackend(
                remote = RedisBackend(fake),
                configuration = configuration,
                invalidations = MutableSharedFlow(),
                scope = backgroundScope,
            )
            val cache = cacheOf(near)
            repeat(2) { cache.get(PROFILES.key("1")) shouldBe Outcome.Success(null) }
            fake.commands.size shouldBe 2
            cache.getOrLoad(PROFILES.key("2"), 1.minutes) { ALICE } shouldBe Outcome.Success(ALICE)
            val written = checkNotNull(fake.last)
            written.words.last() shouldBe "NX"
        }
    }
})
