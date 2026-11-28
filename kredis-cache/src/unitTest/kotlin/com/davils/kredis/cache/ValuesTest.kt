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
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.cache.fixture.PROFILES
import com.davils.kredis.cache.internal.Names
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.reply.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val ID: String = "1"
private const val OTHER_ID: String = "2"
private const val SPORT: String = "sport"
private const val BROKEN: String = "broken"
private const val UNREADABLE: String = "unreadable"
private const val HIDDEN: String = "never-shown"
private val CONNECT: ClientFailure = ClientFailure.Connection(Phase.Connect)

class ValuesTest : FunSpec({
    context("a failure of a cache") {
        test("equals a failure of the same kind and content") {
            CacheFailure.Unavailable(CONNECT) shouldBe CacheFailure.Unavailable(CONNECT)
            CacheFailure.Unavailable(CONNECT).hashCode() shouldBe CacheFailure.Unavailable(CONNECT).hashCode()
            CacheFailure.Unavailable(CONNECT) shouldNotBe CacheFailure.Unavailable(ClientFailure.Closed)
            CacheFailure.Unavailable(CONNECT) shouldNotBe CacheFailure.Corrupt
            CacheFailure.InvalidLifetime(1.seconds) shouldBe CacheFailure.InvalidLifetime(1.seconds)
            CacheFailure.InvalidLifetime(1.seconds).hashCode() shouldBe 1.seconds.hashCode()
            CacheFailure.InvalidLifetime(1.seconds) shouldNotBe CacheFailure.InvalidLifetime(2.seconds)
            CacheFailure.InvalidLifetime(1.seconds) shouldNotBe CacheFailure.Corrupt
        }

        test("describes itself without a value") {
            CacheFailure.Unavailable(CONNECT).toString() shouldContain "Unavailable"
            CacheFailure.Corrupt.toString() shouldBe "Corrupt"
            CacheFailure.Corrupt.message shouldContain "type"
            CacheFailure.InvalidLifetime(1.seconds).toString() shouldBe "InvalidLifetime(1s)"
            CacheFailure.InvalidLifetime(1.seconds).message shouldContain "positive"
        }
    }

    context("a key of a cache") {
        test("equals a key of the same namespace and id") {
            val sport = Namespace.of(SPORT, Codecs.utf8)
            PROFILES.key(ID) shouldBe PROFILES.key(ID)
            PROFILES.key(ID).hashCode() shouldBe PROFILES.key(ID).hashCode()
            PROFILES.key(ID) shouldNotBe PROFILES.key(OTHER_ID)
            PROFILES.key(ID) shouldNotBe sport.key(ID)
            PROFILES.key(ID) shouldNotBe ID
        }
    }

    context("a namespace") {
        test("equals a namespace of the same name") {
            Namespace.of(SPORT, Codecs.utf8) shouldBe Namespace.of(SPORT, Codecs.utf8)
            Namespace.of(SPORT, Codecs.utf8).hashCode() shouldBe SPORT.hashCode()
            Namespace.of(SPORT, Codecs.utf8) shouldNotBe PROFILES
            Namespace.of(SPORT, Codecs.utf8) shouldNotBe SPORT
        }
    }

    context("names") {
        test("of namespaces take lower case letters, digits and separators after a letter or digit") {
            listOf("a", "a.b_c-d", "0z").map(Names::isName) shouldBe listOf(true, true, true)
            listOf("-a", "aB", "a b", "").map(Names::isName) shouldBe listOf(false, false, false, false)
        }

        test("of keys take well-formed text without control characters") {
            PROFILES.keyOrNull("a\uD800") shouldBe null
            PROFILES.keyOrNull("\uDC00a") shouldBe null
            PROFILES.keyOrNull("a\u0000") shouldBe null
            PROFILES.keyOrNull("") shouldBe null
            PROFILES.keyOrNull("a".repeat(Limits.MAX_ID_LENGTH + 1)) shouldBe null
            PROFILES.keyOrNull("a".repeat(Limits.MAX_ID_LENGTH)) shouldNotBe null
            PROFILES.keyOrNull("caf\u00e9 \uD83D\uDE00") shouldNotBe null
        }

        test("of tenants take letters of both cases, digits and separators") {
            listOf("Acme", "a-B_c.9").map(Names::isTenant) shouldBe listOf(true, true)
            listOf(".a", "a/b", "ä", "").map(Names::isTenant) shouldBe listOf(false, false, false, false)
            Tenant.parse("Acme").toString() shouldBe "Tenant(Acme)"
        }
    }

    context("the configuration") {
        test("has defaults and describes itself") {
            val configuration = CacheBuilder().build()
            configuration.toString() shouldContain "maxEntries=${configuration.maxEntries}"
            configuration.nearCache.lifetime shouldBe NearCacheBuilder.DEFAULT_LIFETIME
            configuration.nearCache.toString() shouldContain "lifetime=5m"
        }

        test("cannot be changed once it was built") {
            val builder = CacheBuilder()
            builder.build()
            shouldThrow<IllegalStateException> { builder.timeSource = TestTimeSource() }
            shouldThrow<IllegalStateException> { builder.maxEntries = 1 }
            val clock = TestTimeSource()
            val configured = CacheBuilder()
            configured.timeSource = clock
            configured.build().timeSource shouldBe clock
        }

        test("refuses more entries than its limit") {
            shouldThrow<ValidationException> { memoryCache { maxEntries = Limits.MAX_ENTRIES + 1 } }
        }

        test("of the near cache refuses a lifetime that is not finite") {
            shouldThrow<ValidationException> { memoryCache { nearCache { lifetime = Duration.INFINITE } } }
            shouldThrow<ValidationException> { memoryCache { nearCache { maxEntries = Limits.MAX_ENTRIES + 1 } } }
        }
    }

    context("a cache") {
        test("reports a codec that cannot read what it wrote as corrupt") {
            val broken = object : Codec<String> {
                override fun encode(value: String): ByteString = Codecs.utf8.encode(value)

                override fun decode(bytes: ByteString): DecodeResult<String> = DecodeResult.Rejected("broken")
            }
            val namespace = Namespace.of(SPORT, broken)

            memoryCache().getOrLoad(namespace.key(ID), 1.seconds) { SPORT } shouldBe
                Outcome.Failure(CacheFailure.Corrupt)
        }

        test("contains a codec that throws") {
            val throwing = object : Codec<String> {
                override fun encode(value: String): ByteString {
                    check(value != BROKEN) { HIDDEN }
                    return Codecs.utf8.encode(value)
                }

                override fun decode(bytes: ByteString): DecodeResult<String> {
                    val text = Codecs.utf8.decode(bytes)
                    check(text != DecodeResult.Decoded(UNREADABLE)) { HIDDEN }
                    return text
                }
            }
            val namespace = Namespace.of(SPORT, throwing)
            val cache = memoryCache()
            val unreadable = namespace.key(OTHER_ID)
            cache.put(unreadable, UNREADABLE, 1.seconds) shouldBe Outcome.Success(Unit)

            cache.put(namespace.key(ID), BROKEN, 1.seconds) shouldBe Outcome.Failure(CacheFailure.Unencodable)
            cache.get(namespace.key(ID)) shouldBe Outcome.Success(null)
            cache.getOrLoad(namespace.key(ID), 1.seconds) { BROKEN } shouldBe Outcome.Failure(CacheFailure.Unencodable)
            cache.get(unreadable) shouldBe Outcome.Failure(CacheFailure.Corrupt)
            cache.getOrLoad(unreadable, 1.seconds) { UNREADABLE } shouldBe Outcome.Failure(CacheFailure.Corrupt)
            CacheFailure.Unencodable.toString() shouldBe "Unencodable"
            CacheFailure.Unencodable.message shouldNotContain HIDDEN
        }

        test("names its backend and its tenant") {
            val cache = memoryCache { name = "app" }
            cache.toString() shouldBe "Cache(app, memory, root)"
            cache.forTenant(Tenant.parse("acme")).toString() shouldBe "Cache(app, memory, Tenant(acme))"
        }
    }
})
