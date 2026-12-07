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
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.tracking.Invalidation
import com.davils.kredis.fixture.fake.FakeCommands
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.minutes

private val ALICE: Profile = Profile(name = "alice", age = 1)
private const val THIRD: Int = 3
private const val STORED: String = """{"name":"alice","age":1}"""
private const val BOB_STORED: String = """{"name":"bob","age":1}"""
private const val SET: String = "SET"
private val BOB: Profile = Profile(name = "bob", age = 1)

private fun nearOf(remote: RedisBackend, invalidations: Flow<Invalidation>, scope: CoroutineScope): NearBackend {
    val builder = CacheBuilder()
    builder.isTracked = true
    builder.nearCache { isEnabled = true }
    return NearBackend(
        remote = remote,
        configuration = builder.build(),
        invalidations = invalidations,
        scope = scope,
    )
}

private fun overwrittenServer(): FakeCommands {
    var stored: Reply = Reply.Bulk(STORED.encodeToByteString())
    return FakeCommands { command ->
        val isWrite = command.name == SET
        if (isWrite) stored = Reply.Bulk(BOB_STORED.encodeToByteString())
        FakeCommands.OK.takeIf { isWrite } ?: stored
    }
}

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

        test("reads every entry from the primary, whose connections are the tracked ones") {
            val fake = FakeCommands { Reply.Nil }
            val safeties = mutableListOf<Safety>()
            val recording = object : Commands {
                override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
                    safeties += command.safety
                    return fake.execute(command)
                }
            }
            val cache = cacheOf(nearOf(RedisBackend(recording), MutableSharedFlow(), backgroundScope))

            cache.get(PROFILES.key("1")) shouldBe Outcome.Success(null)

            safeties shouldBe listOf(Safety.Idempotent)
        }

        test("never keeps a value read while its own write was under way") {
            val fake = overwrittenServer()
            val reading = CompletableDeferred<Unit>()
            val written = CompletableDeferred<Unit>()
            val gated = object : Commands {
                override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
                    val isWrite = command.name == SET
                    if (isWrite) reading.await()
                    val result = fake.execute(command)
                    written.takeIf { isWrite }?.complete(Unit)
                    reading.takeUnless { isWrite }?.complete(Unit)
                    if (!isWrite) written.await()
                    return result
                }
            }
            val cache = cacheOf(nearOf(RedisBackend(gated), MutableSharedFlow(), backgroundScope))
            val key = PROFILES.key("1")

            val putting = async { cache.put(key, BOB, 1.minutes) }
            testScheduler.runCurrent()
            cache.get(key) shouldBe Outcome.Success(ALICE)
            putting.await() shouldBe Outcome.Success(Unit)

            cache.get(key) shouldBe Outcome.Success(BOB)
            fake.commands.count { command -> command.name == "GET" } shouldBe 2
        }

        test("hears an invalidation sent right after it was built") {
            val fake = FakeCommands { Reply.Bulk(STORED.encodeToByteString()) }
            val invalidations = MutableSharedFlow<Invalidation>()
            val remote = RedisBackend(fake)
            val cache = cacheOf(nearOf(remote, invalidations, backgroundScope))
            val key = PROFILES.key("1")

            cache.get(key)
            invalidations.emit(Invalidation.Changed(listOf(remote.keyOf("test:root:profiles:1"))))
            cache.get(key)

            fake.commands.size shouldBe 2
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
