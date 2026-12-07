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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.meterRegistry
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.cache.fixture.PROFILES
import com.davils.kredis.cache.fixture.Profile
import com.davils.kredis.cache.fixture.cacheOf
import com.davils.kredis.cache.internal.Backend
import com.davils.kredis.cache.internal.CacheTelemetry
import com.davils.kredis.cache.internal.MemoryBackend
import com.davils.kredis.cache.internal.RedisBackend
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val AGE: Int = 42
private const val CALLERS: Int = 20
private const val HIDDEN: String = "never-shown"
private const val DEGRADED: Int = 3
private const val DOWN: Int = 7
private val ALICE: Profile = Profile(name = "alice", age = AGE)
private const val MILLIS: String = "60000"
private const val ENTRY: String = "kredis:cache:app:root:profiles:1"
private const val STORED: String = """{"name":"alice","age":42}"""
private val BOB: Profile = Profile(name = "bob", age = AGE)
private val LIFETIME: Duration = 1.minutes
private val DOWN_REPLY: Reply = Reply.Error("ERR down")

private fun pageOf(cursor: String, keys: List<String>): Reply {
    val found = Reply.Elements(keys.map { key -> Reply.Bulk(key.encodeToByteString()) })
    return Reply.Elements(listOf(Reply.Bulk(cursor.encodeToByteString()), found))
}

@OptIn(ExperimentalAtomicApi::class)
class CacheTest : FunSpec({
    context("a cache in memory") {
        test("keeps values for their lifetime and forgets invalidated ones") {
            val cache = memoryCache { name = "users" }
            val key = PROFILES.key("1")
            cache.get(key) shouldBe Outcome.Success(null)
            cache.put(key, ALICE, LIFETIME) shouldBe Outcome.Success(Unit)
            cache.get(key) shouldBe Outcome.Success(ALICE)
            cache.invalidate(key) shouldBe Outcome.Success(Unit)
            cache.get(key) shouldBe Outcome.Success(null)
            cache.toString() shouldBe "Cache(users, memory, root)"
        }

        test("forgets a whole namespace of one tenant") {
            val cache = memoryCache()
            val acme = cache.forTenant(Tenant.parse("acme"))
            val other = cache.forTenant(Tenant.parse("other"))
            val key = PROFILES.key("1")
            acme.put(key, ALICE, LIFETIME)
            other.put(key, ALICE, LIFETIME)
            cache.put(key, ALICE, LIFETIME)
            acme.invalidateAll(PROFILES) shouldBe Outcome.Success(Unit)
            acme.get(key) shouldBe Outcome.Success(null)
            other.get(key) shouldBe Outcome.Success(ALICE)
            cache.get(key) shouldBe Outcome.Success(ALICE)
            acme.tenant shouldBe Tenant.parse("acme")
        }

        test("refuses a lifetime that is not positive and finite") {
            val cache = memoryCache()
            val key = PROFILES.key("1")
            cache.put(key, ALICE, Duration.ZERO) shouldBe Outcome.Failure(CacheFailure.InvalidLifetime(Duration.ZERO))
            cache.put(key, ALICE, Duration.INFINITE).shouldBeInstanceOf<Outcome.Failure<CacheFailure.InvalidLifetime>>()
        }

        test("loads a missing value once for every caller that asks at once") {
            val cache = memoryCache()
            val key = PROFILES.key("1")
            val loads = AtomicInt(0)
            val values = coroutineScope {
                List(CALLERS) {
                    async {
                        cache.getOrLoad(key, LIFETIME) {
                            loads += 1
                            delay(10.milliseconds)
                            ALICE
                        }
                    }
                }.awaitAll()
            }
            values.toSet() shouldBe setOf(Outcome.Success(ALICE))
            loads.load() shouldBe 1
            cache.getOrLoad(key, LIFETIME) { error("must not load") } shouldBe Outcome.Success(ALICE)
            cache.getOrLoad(PROFILES.key("2"), Duration.ZERO) { ALICE } shouldBe Outcome.Success(ALICE)
            cache.get(PROFILES.key("2")) shouldBe Outcome.Success(null)
        }

        test("is checked when it is described") {
            shouldThrow<ValidationException> { memoryCache { name = "Bad Name" } }
            shouldThrow<ValidationException> { memoryCache { maxEntries = 0 } }
            shouldThrow<ValidationException> { memoryCache { nearCache { isEnabled = true } } }
            shouldThrow<ValidationException> {
                memoryCache {
                    nearCache {
                        maxEntries = 0
                        lifetime = Duration.ZERO
                    }
                }
            }
        }
    }

    context("a cache in Redis") {
        test("writes values with their lifetime under its prefix") {
            val fake = FakeCommands { Reply.Status("OK") }
            val cache = cacheOf(RedisBackend(fake), name = "app")
            cache.put(PROFILES.key("1"), ALICE, LIFETIME)
            fake.last?.words shouldBe listOf(
                "SET",
                ENTRY,
                STORED,
                "PX",
                MILLIS,
            )
            cache.forTenant(Tenant.parse("acme")).invalidate(PROFILES.key("1"))
            fake.last?.words shouldBe listOf("UNLINK", "kredis:cache:app:tenants/acme:profiles:1")
        }

        test("treats a value of another type as corrupt and loads it instead") {
            val fake = FakeCommands { Reply.Bulk("not json".encodeToByteString()) }
            val cache = cacheOf(RedisBackend(fake))
            cache.get(PROFILES.key("1")) shouldBe Outcome.Failure(CacheFailure.Corrupt)
            cache.getOrLoad(PROFILES.key("1"), LIFETIME) { ALICE } shouldBe Outcome.Success(ALICE)
        }

        test("reports a backend that does not answer and loads instead") {
            val failure = ClientFailure.Connection(Phase.Connect)
            val fake = FakeCommands { DOWN_REPLY }
            val cache = cacheOf(RedisBackend(fake))
            cache.get(PROFILES.key("1")).shouldBeInstanceOf<Outcome.Failure<CacheFailure.Unavailable>>()
            cache.getOrLoad(PROFILES.key("1"), LIFETIME) { ALICE } shouldBe Outcome.Success(ALICE)
            CacheFailure.Unavailable(failure).message shouldNotContain HIDDEN
        }

        test("degrades after three failures in a row and is down after ten") {
            val cache = cacheOf(RedisBackend(FakeCommands { DOWN_REPLY }))
            cache.check().status shouldBe HealthStatus.Up
            repeat(DEGRADED) { cache.get(PROFILES.key("1")) }
            cache.check().status shouldBe HealthStatus.Degraded
            repeat(DOWN) { cache.get(PROFILES.key("1")) }
            cache.check().status shouldBe HealthStatus.Down
        }

        test("forgets a namespace by scanning its keys in batches and escaping the pattern") {
            val pages = listOf(pageOf("7", listOf("k1")), pageOf("0", emptyList()))
            val served = AtomicInt(0)
            val fake = FakeCommands { command ->
                val isScan = command.name == "SCAN"
                Reply.Integer(1).takeUnless { isScan } ?: pages[served.incrementAndFetch() - 1]
            }
            val cache = cacheOf(RedisBackend(fake), name = "app").forTenant(Tenant.parse("a-b"))
            cache.invalidateAll(PROFILES) shouldBe Outcome.Success(Unit)
            fake.commands.map { command -> command.words } shouldBe listOf(
                listOf("SCAN", "0", "MATCH", """kredis:cache:app:tenants/a\-b:profiles:*""", "COUNT", "500"),
                listOf("UNLINK", "k1"),
                listOf("SCAN", "7", "MATCH", """kredis:cache:app:tenants/a\-b:profiles:*""", "COUNT", "500"),
            )
        }

        test("fails a scan the server refuses or answers in another shape") {
            val refused = cacheOf(RedisBackend(FakeCommands { Reply.Error("ERR no") }))
            refused.invalidateAll(PROFILES).shouldBeInstanceOf<Outcome.Failure<CacheFailure.Unavailable>>()
            val odd = cacheOf(RedisBackend(FakeCommands { Reply.Integer(1) }))
            odd.invalidateAll(PROFILES).shouldBeInstanceOf<Outcome.Failure<CacheFailure.Unavailable>>()
        }
    }

    context("names") {
        test("are checked before a key is built") {
            Namespace.ofOrNull("Bad", Codecs.utf8) shouldBe null
            Namespace.ofOrNull("a".repeat(Limits.MAX_NAME_LENGTH + 1), Codecs.utf8) shouldBe null
            shouldThrow<IllegalArgumentException> { Namespace.of("", Codecs.utf8) }
            PROFILES.keyOrNull("") shouldBe null
            PROFILES.keyOrNull("a\nb") shouldBe null
            PROFILES.keyOrNull("a".repeat(Limits.MAX_ID_LENGTH)) shouldBe PROFILES.key("a".repeat(Limits.MAX_ID_LENGTH))
            PROFILES.keyOrNull("a".repeat(Limits.MAX_ID_LENGTH + 1)) shouldBe null
            shouldThrow<IllegalArgumentException> { PROFILES.key("") }
            Tenant.parseOrNull(".hidden") shouldBe null
            Tenant.parseOrNull("a".repeat(Limits.MAX_TENANT_LENGTH + 1)) shouldBe null
            shouldThrow<IllegalArgumentException> { Tenant.parse("a b") }
            PROFILES.key(HIDDEN).toString() shouldNotContain HIDDEN
            PROFILES.toString() shouldBe "Namespace(profiles)"
        }
    }

    context("the meters") {
        test("count operations, lookups and loads") {
            val registry = meterRegistry()
            val cache = memoryCache { meters = registry }
            cache.getOrLoad(PROFILES.key("1"), LIFETIME) { ALICE }
            cache.get(PROFILES.key("1"))
            val names = registry.snapshot().families.map { family -> family.descriptor.name.value }
            names shouldContainAll listOf(CacheTelemetry.OPERATIONS, CacheTelemetry.LOOKUPS, CacheTelemetry.LOADS)
        }
    }

    context("the outcomes") {
        test("are counted for every kind of failure and for joined loads") {
            val registry = meterRegistry()
            val down = cacheOf(RedisBackend(FakeCommands { DOWN_REPLY }), registry = registry)
            down.get(PROFILES.key("1"))
            val corrupt = cacheOf(
                RedisBackend(FakeCommands { Reply.Bulk("x".encodeToByteString()) }),
                registry = registry,
            )
            corrupt.get(PROFILES.key("1")) shouldBe Outcome.Failure(CacheFailure.Corrupt)
            val memory = memoryCache { meters = registry }
            memory.put(PROFILES.key("1"), ALICE, Duration.ZERO) shouldBe
                Outcome.Failure(CacheFailure.InvalidLifetime(Duration.ZERO))
            coroutineScope {
                val loads = (1..CALLERS).map {
                    async {
                        memory.getOrLoad(PROFILES.key("2"), LIFETIME) {
                            delay(10.milliseconds)
                            ALICE
                        }
                    }
                }
                loads.awaitAll()
            }
            val names = registry.snapshot().families.map { family -> family.descriptor.name.value }
            names shouldContainAll listOf(CacheTelemetry.OPERATIONS, CacheTelemetry.LOADS)
        }
    }

    context("a scan") {
        test("fails on a page without a list of keys or without a cursor") {
            val shapes = listOf(
                Reply.Elements(listOf(Reply.Bulk("0".encodeToByteString()), Reply.Integer(1))),
                Reply.Elements(emptyList()),
            )
            shapes.forEach { shape ->
                val cache = cacheOf(RedisBackend(FakeCommands { shape }))
                cache.invalidateAll(PROFILES).shouldBeInstanceOf<Outcome.Failure<CacheFailure.Unavailable>>()
            }
        }

        test("stops when the keys it found cannot be unlinked") {
            val fake = FakeCommands { command ->
                val isScan = command.name == "SCAN"
                Reply.Error("ERR no").takeUnless { isScan } ?: pageOf("0", listOf("k1"))
            }
            val cache = cacheOf(RedisBackend(fake))
            cache.invalidateAll(PROFILES).shouldBeInstanceOf<Outcome.Failure<CacheFailure.Unavailable>>()
        }
    }

    context("a load") {
        test("never overwrites a put that happened while it loaded") {
            val cache = memoryCache()
            val key = PROFILES.key("1")

            val loaded = cache.getOrLoad(key, LIFETIME) {
                cache.put(key, BOB, LIFETIME)
                ALICE
            }

            loaded shouldBe Outcome.Success(ALICE)
            cache.get(key) shouldBe Outcome.Success(BOB)
        }

        test("never brings back a value invalidated while it loaded") {
            val cache = memoryCache()
            val key = PROFILES.key("1")

            cache.getOrLoad(key, LIFETIME) {
                cache.invalidate(key)
                ALICE
            }
            cache.getOrLoad(PROFILES.key("2"), LIFETIME) {
                cache.invalidateAll(PROFILES)
                ALICE
            }

            cache.get(key) shouldBe Outcome.Success(null)
            cache.get(PROFILES.key("2")) shouldBe Outcome.Success(null)
        }

        test("forgets its value again when an invalidation lands while it is written") {
            val memory = MemoryBackend(CacheBuilder().build())
            val racers = mutableListOf<suspend () -> Unit>()
            val racing = object : Backend by memory {
                override suspend fun putAbsent(
                    key: String,
                    value: ByteString,
                    lifetime: Duration,
                ): Outcome<Unit, CacheFailure> {
                    val written = memory.putAbsent(key, value, lifetime)
                    racers.forEach { racer -> racer() }
                    return written
                }
            }
            val cache = cacheOf(racing)
            val key = PROFILES.key("1")
            racers += { val _ = cache.invalidate(key) }

            cache.getOrLoad(key, LIFETIME) { ALICE } shouldBe Outcome.Success(ALICE)

            cache.get(key) shouldBe Outcome.Success(null)
        }

        test("writes back to Redis only where no other process wrote, unless the stored value was corrupt") {
            val missing = FakeCommands { command -> Reply.Nil.takeIf { command.name == "GET" } ?: Reply.Nil }
            cacheOf(RedisBackend(missing), name = "app").getOrLoad(PROFILES.key("1"), LIFETIME) { ALICE } shouldBe
                Outcome.Success(ALICE)
            missing.last?.words shouldBe listOf(
                "SET",
                ENTRY,
                STORED,
                "PX",
                MILLIS,
                "NX",
            )
            val corrupt = FakeCommands { command ->
                Reply.Bulk("x".encodeToByteString()).takeIf { command.name == "GET" } ?: Reply.Status("OK")
            }
            cacheOf(RedisBackend(corrupt)).getOrLoad(PROFILES.key("1"), LIFETIME) { ALICE }
            val written = checkNotNull(corrupt.last)
            written.words.last() shouldBe MILLIS
        }
    }

    context("a cache in memory with few entries") {
        test("keeps its index of keys small") {
            val cache = memoryCache { maxEntries = 2 }
            repeat(CALLERS) { index -> cache.put(PROFILES.key("$index"), ALICE, LIFETIME) }
            cache.invalidateAll(PROFILES) shouldBe Outcome.Success(Unit)
            cache.get(PROFILES.key("1")) shouldBe Outcome.Success(null)
        }
    }
})
