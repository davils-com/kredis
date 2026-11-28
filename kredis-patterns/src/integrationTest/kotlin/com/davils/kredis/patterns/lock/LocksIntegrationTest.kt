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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.patterns.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.commands.key.Keys
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import com.davils.kredis.pubsub.pubSub
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeStrictlyIncreasing
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.update
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val HOLDERS: Int = 2
private const val ROUNDS: Int = 10
private const val LOCK_PREFIX: String = "kredis:lock:"

private const val LIMITED_USER: String = "locker"
private const val LIMITED_PASSPHRASE: String = "locker-pass"

private val limitedUser: Command<Unit> = command(name = "ACL", decoder = Decoders.ok, subcommand = "SETUSER") {
    listOf(LIMITED_USER, "on", ">$LIMITED_PASSPHRASE", "~*", "&none-*", "+@all").forEach(::token)
}

private fun nameOf(): String = "orders-${UUID.randomUUID()}"

class LocksIntegrationTest : FunSpec({
    context("a lock").config(enabledIf = { Docker.isAvailable }) {
        test("is held by one owner at a time and fenced") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val name = nameOf()
                val inside = AtomicInt(0)
                val most = AtomicInt(0)
                val contenders = listOf(locks(first), locks(second)).flatMap { locks ->
                    List(HOLDERS) {
                        async {
                            List(ROUNDS) {
                                val done = locks.withLock(name, wait = 30.seconds) { lease ->
                                    val now = inside.incrementAndFetch()
                                    most.update { previous -> maxOf(a = previous, b = now) }
                                    delay(5.milliseconds)
                                    inside.decrementAndFetch()
                                    lease.fence
                                }
                                done.shouldBeInstanceOf<Outcome.Success<Long>>().value
                            }
                        }
                    }
                }

                val fences = contenders.awaitAll().flatten()

                most.load() shouldBe 1
                fences.sorted().shouldBeStrictlyIncreasing()
                fences.toSet().size shouldBe fences.size
                first.close()
                second.close()
            }
        }

        test("outlives its lease time while the work runs and refuses others") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val name = nameOf()
                val holder = locks(first) { leaseTime = 1.seconds }
                val other = locks(second) { leaseTime = 1.seconds }

                val outcome = holder.withLock(name) {
                    delay(2_500.milliseconds)
                    other.acquire(name)
                }

                outcome shouldBe Outcome.Success(Outcome.Failure(LockFailure.Busy))
                other.acquire(name).shouldBeInstanceOf<Outcome.Success<Lease>>()
                first.close()
                second.close()
            }
        }

        test("cancels the work once another owner took the lock over") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val name = nameOf()
                val holder = locks(first) { leaseTime = 1.seconds }
                val thief = locks(second) { leaseTime = 30.seconds }

                val outcome = holder.withLock(name) {
                    second.execute(Keys.delete(listOf(Key.of("$LOCK_PREFIX{$name}"))))
                    thief.acquire(name).shouldBeInstanceOf<Outcome.Success<Lease>>()
                    awaitCancellation()
                }

                outcome shouldBe Outcome.Failure(LockFailure.Lost)
                first.close()
                second.close()
            }
        }

        test("wakes a waiter as soon as the holder releases it") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val listening = CoroutineScope(coroutineContext + Job())
                val signals = pubSub(second, listening)
                val name = nameOf()
                val holder = locks(first)
                val waiter = locks(second) {
                    retryInterval = 20.seconds
                    pubSub = signals
                }
                val lease = holder.acquire(name).shouldBeInstanceOf<Outcome.Success<Lease>>().value
                val started = TimeSource.Monotonic.markNow()
                val waiting = async { waiter.acquire(name, wait = 30.seconds) }
                delay(500.milliseconds)
                lease.release() shouldBe Outcome.Success(true)

                waiting.await().shouldBeInstanceOf<Outcome.Success<Lease>>()
                started.elapsedNow() shouldBeLessThan 10.seconds
                waiter.configuration.toString() shouldContain "pubSub=true"
                signals.close()
                listening.cancel()
                first.close()
                second.close()
            }
        }

        test("falls back to asking again when the server refuses the channel of the releases") {
            coroutineScope {
                val server = Servers.secured()
                val admin = TestClients.secured(this, server)
                admin.execute(limitedUser).shouldBeInstanceOf<Outcome.Success<Unit>>()
                val limited = TestClients.secured(this, server) {
                    credentials(LIMITED_USER, SecretText.of(LIMITED_PASSPHRASE))
                }
                val listening = CoroutineScope(coroutineContext + Job())
                val signals = pubSub(limited, listening)
                val name = nameOf()
                val holder = locks(admin)
                val lease = holder.acquire(name).shouldBeInstanceOf<Outcome.Success<Lease>>().value
                val waiter = locks(limited) {
                    retryInterval = 200.milliseconds
                    pubSub = signals
                }
                val waiting = async { waiter.acquire(name, wait = 10.seconds) }
                delay(500.milliseconds)
                lease.release() shouldBe Outcome.Success(true)

                waiting.await().shouldBeInstanceOf<Outcome.Success<Lease>>()
                signals.close()
                listening.cancel()
                admin.close()
                limited.close()
            }
        }

        test("asks again without Pub/Sub until the holder releases it") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val name = nameOf()
                val holder = locks(client)
                val waiter = locks(client) { retryInterval = 100.milliseconds }
                val lease = holder.acquire(name).shouldBeInstanceOf<Outcome.Success<Lease>>().value
                val waiting = async { waiter.acquire(name, wait = 10.seconds) }
                delay(300.milliseconds)
                lease.release()

                val next = waiting.await().shouldBeInstanceOf<Outcome.Success<Lease>>().value
                next.fence shouldBe lease.fence + 1
                client.close()
            }
        }
    }
})
