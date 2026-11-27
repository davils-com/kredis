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
import com.davils.kredis.commands.Hashes
import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.Sets
import com.davils.kredis.commands.Strings
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.commands.list.ListEnd
import com.davils.kredis.commands.list.Lists
import com.davils.kredis.commands.sortedset.SortedSets
import com.davils.kredis.commands.stream.Streams
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.RedisContainer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val KEY: String = "key"
private const val MEMBER: String = "member"
private const val ENCODING: String = "embstr"
private const val BLOOM_ADD: String = "BF.ADD"

private val PAYLOAD: Value = Value.of("payload")
private val OTHER: Value = Value.of("other")

private fun epochMillisecondsFromNow(minutes: Int): Instant {
    val later = Clock.System.now() + minutes.minutes
    return Instant.fromEpochMilliseconds(later.toEpochMilliseconds())
}

class KeysIntegrationTest : FunSpec({
    context("keys with their time to live, expire time, type, rename and copy").config(
        enabledIf = { Docker.isAvailable },
    ) {
        protocols.forEach { protocol ->
            test("counts, touches and deletes keys over $protocol") {
                connected(protocol) { client ->
                    val first = unique(KEY)
                    val second = unique(KEY)
                    val missing = unique(KEY)
                    client.execute(Strings.setMany(mapOf(first to PAYLOAD, second to PAYLOAD))).value()
                    client.execute(Keys.exists(listOf(first, second, missing))).value() shouldBe 2L
                    client.execute(Keys.touch(listOf(first, missing))).value() shouldBe 1L
                    client.execute(Keys.matching(Pattern.prefix(first))).value() shouldBe listOf(first)
                    val random = client.execute(Keys.randomKey()).value()
                    random.shouldNotBeNull()
                    client.execute(Keys.delete(listOf(first, missing))).value() shouldBe 1L
                    client.execute(Keys.unlink(listOf(second))).value() shouldBe 1L
                    client.execute(Keys.exists(listOf(first, second))).value() shouldBe 0L
                }
            }

            test("reports the time to live and the expire time over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Keys.timeToLive(key)).value() shouldBe TimeToLive.Missing
                    client.execute(Keys.expireTime(key)).value() shouldBe ExpireTime.Missing
                    client.execute(Keys.expire(key, Expiry.In(1.minutes))).value() shouldBe false
                    client.execute(Strings.set(key, PAYLOAD)).value()
                    client.execute(Keys.timeToLive(key)).value() shouldBe TimeToLive.Persistent
                    client.execute(Keys.expireTime(key)).value() shouldBe ExpireTime.Persistent
                    client.execute(Keys.expire(key, Expiry.In(1.minutes))).value() shouldBe true
                    val living = client.execute(Keys.timeToLive(key)).value()
                    val remaining = living.shouldBeInstanceOf<TimeToLive.Expiring>().remaining
                    remaining.inWholeMilliseconds shouldBeInRange 1L..1.minutes.inWholeMilliseconds
                    val at = epochMillisecondsFromNow(minutes = 2)
                    client.execute(Keys.expire(key, Expiry.At(at))).value() shouldBe true
                    client.execute(Keys.expireTime(key)).value() shouldBe ExpireTime.At(at)
                    client.execute(Keys.persist(key)).value() shouldBe true
                    client.execute(Keys.persist(key)).value() shouldBe false
                }
            }

            test("honours the conditions of an expiry over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Strings.set(key, PAYLOAD)).value()
                    val expiring = Keys.expire(key, Expiry.In(1.hours), ExpireCondition.IfExpiring)
                    client.execute(expiring).value() shouldBe false
                    val first = Keys.expire(key, Expiry.In(1.minutes), ExpireCondition.IfNoExpiry)
                    client.execute(first).value() shouldBe true
                    client.execute(first).value() shouldBe false
                    val earlier = Keys.expire(key, Expiry.In(1.hours), ExpireCondition.IfEarlier)
                    client.execute(earlier).value() shouldBe false
                    val later = Keys.expire(key, Expiry.In(1.hours), ExpireCondition.IfLater)
                    client.execute(later).value() shouldBe true
                    client.execute(expiring).value() shouldBe true
                }
            }

            test("names the type of every kind of key over $protocol") {
                connected(protocol) { client ->
                    val fields = mapOf(Value.of(MEMBER) to PAYLOAD)
                    val writes = mapOf(
                        KeyType.String to { key: Key -> Strings.set(key, PAYLOAD) },
                        KeyType.List to { key: Key -> Lists.push(key, listOf(PAYLOAD), ListEnd.Right) },
                        KeyType.Set to { key: Key -> Sets.add(key, listOf(PAYLOAD)) },
                        KeyType.SortedSet to { key: Key -> SortedSets.add(key, mapOf(PAYLOAD to 1.0)) },
                        KeyType.Hash to { key: Key -> Hashes.set(key, fields) },
                        KeyType.Stream to { key: Key -> Streams.add(key, fields) },
                    )
                    writes.forEach { (expected, write) ->
                        val key = unique(KEY)
                        client.execute(write(key)).value()
                        client.execute(Keys.type(key)).value() shouldBe expected
                    }
                    client.execute(Keys.type(unique(KEY))).value() shouldBe KeyType.None
                    val filter = unique(KEY)
                    val bloom = command(BLOOM_ADD, Decoders.boolean) {
                        key(filter)
                        value(PAYLOAD)
                    }
                    client.execute(bloom).value() shouldBe true
                    client.execute(Keys.type(filter)).value() shouldBe KeyType.Other
                }
            }

            test("renames keys with and without replacing the target over $protocol") {
                connected(protocol) { client ->
                    val source = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Strings.setMany(mapOf(source to PAYLOAD, target to OTHER))).value()
                    val refused = Keys.rename(source = source, target = target, isReplacing = false)
                    client.execute(refused).value() shouldBe false
                    client.execute(Keys.rename(source = source, target = target)).value() shouldBe true
                    client.execute(Strings.get(target)).value() shouldBe PAYLOAD
                    val back = Keys.rename(source = target, target = source, isReplacing = false)
                    client.execute(back).value() shouldBe true
                    client.execute(Keys.exists(listOf(source, target))).value() shouldBe 1L
                }
            }

            test("copies keys within and across databases over $protocol") {
                connected(protocol) { client ->
                    val source = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Strings.set(source, PAYLOAD)).value()
                    client.execute(Keys.copy(source, target)).value() shouldBe true
                    client.execute(Strings.set(source, OTHER)).value()
                    client.execute(Keys.copy(source, target)).value() shouldBe false
                    client.execute(Keys.copy(source, target, isReplacing = true)).value() shouldBe true
                    client.execute(Strings.get(target)).value() shouldBe OTHER
                    val database = (client.configuration.endpoint.database + 1) % RedisContainer.DATABASES
                    val elsewhere = Keys.copy(source, target, database = database)
                    client.execute(elsewhere).value() shouldBe true
                    client.execute(elsewhere).value() shouldBe false
                    connected(protocol, database = database) { other ->
                        other.execute(Strings.get(target)).value() shouldBe OTHER
                        other.execute(Keys.delete(listOf(target))).value() shouldBe 1L
                    }
                }
            }

            test("dumps and restores keys and inspects their objects over $protocol") {
                connected(protocol) { client ->
                    val source = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Keys.dump(source)).value() shouldBe null
                    client.execute(Keys.encoding(source)).value() shouldBe null
                    client.execute(Keys.idleTime(source)).value() shouldBe null
                    client.execute(Strings.set(source, PAYLOAD)).value()
                    client.execute(Keys.encoding(source)).value() shouldBe ENCODING
                    val idle = client.execute(Keys.idleTime(source)).value()
                    idle.shouldNotBeNull()
                    val dump = client.execute(Keys.dump(source)).value()
                    val dumped = dump.shouldNotBeNull()
                    client.execute(Keys.restore(target, dumped, timeToLive = 1.minutes)).value()
                    client.execute(Strings.get(target)).value() shouldBe PAYLOAD
                    client.execute(Keys.restore(target, dumped, isReplacing = true)).value()
                    client.execute(Keys.timeToLive(target)).value() shouldBe TimeToLive.Persistent
                    val members = client.execute(Keys.matching(Pattern.literal(target))).value()
                    members shouldContainExactlyInAnyOrder listOf(target)
                }
            }
        }
    }
})
