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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.command
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.incr
import com.davils.kredis.core.fixture.push
import com.davils.kredis.core.fixture.raw
import com.davils.kredis.core.fixture.set
import com.davils.kredis.core.fixture.value
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.tracking.Invalidation
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PARALLEL: Int = 100
private const val QUEUE: String = "queue"
private const val JOB: String = "job"
private const val LIST: String = "list"
private const val WATCHED: String = "t"
private const val TRACKED: String = "tracked"
private const val CONFIRMATION_SIZE: Int = 3

class ClientIntegrationTest : FunSpec({
    context("a plain server").config(enabledIf = { Docker.isAvailable }) {
        test("runs commands, pipelines and many callers on one connection") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                client.connect().value().protocol shouldBe Protocol.Resp3
                client.execute(set(key = "a", value = "1")).value()
                client.execute(get("a")).value() shouldBe "1"
                val counted = (1..PARALLEL).map { async { client.execute(incr("n")) } }.awaitAll()
                counted.map { outcome -> outcome.value() }.toSet().size shouldBe PARALLEL
                val queued = client.pipeline { (1..PARALLEL).map { queue(incr("p")) } }.value()
                queued.last().result.value() shouldBe PARALLEL.toLong()
                client.close()
            }
        }

        test("reports errors of the server with their code") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                client.execute(set(key = LIST, value = "x")).value()
                val lpush = command("LPUSH", Decoders.integer) {
                    key(Key.of(LIST))
                    token("y")
                }
                client.execute(lpush).failsWith<ClientFailure.Server>().code shouldBe ErrorCode.WrongType
                client.close()
            }
        }

        test("commits and aborts transactions") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val committing = client.transaction {
                    watch(listOf(Key.of(WATCHED)))
                    commit { queue(incr(WATCHED)) }
                }
                val committed = committing.value()
                committed.shouldBeInstanceOf<TransactionResult.Committed<*>>()
                val other = TestClients.plain(this, Servers.plain, database = client.configuration.endpoint.database)
                val aborting = client.transaction {
                    watch(listOf(Key.of(WATCHED)))
                    other.execute(incr(WATCHED)).value()
                    commit { queue(incr(WATCHED)) }
                }
                val aborted = aborting.value()
                aborted shouldBe TransactionResult.Aborted
                other.close()
                client.close()
            }
        }

        test("blocks on an exclusive connection while others go on") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val popped = async {
                    client.exclusive {
                        val pop = command("BLPOP", Decoders.list(Decoders.text)) {
                            key(Key.of(QUEUE))
                            number(0L)
                        }
                        block(BlockingCommand(pop, timeout = null))
                    }
                }
                delay(100.milliseconds)
                client.execute(push(key = QUEUE, value = JOB)).value()
                val pop = popped.await().value()
                pop.value() shouldBe listOf(QUEUE, JOB)
                client.close()
            }
        }

        test("reconnects after the server killed its connections") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain) { name = "killed" }
                client.execute(set(key = "k", value = "v")).value()
                Servers.plain.cli("CLIENT", "KILL", "TYPE", "normal")
                delay(100.milliseconds)
                client.execute(get("k")).value() shouldBe "v"
                client.close()
            }
        }

        test("speaks RESP2 when asked to") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain) { protocol = Protocol.Resp2 }
                client.connect().value().protocol shouldBe Protocol.Resp2
                client.execute(raw("PING")).value() shouldBe Reply.Status("PONG")
                client.close()
            }
        }

        test("hears about keys other clients changed") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain) { tracking { isEnabled = true } }
                val shared = client.configuration.endpoint.database
                val writer = TestClients.plain(this, Servers.plain, database = shared)
                client.execute(get(TRACKED)).value()
                val next = async { client.invalidations.first() }
                delay(100.milliseconds)
                writer.execute(set(key = TRACKED, value = "new")).value()
                next.await() shouldBe Invalidation.Changed(listOf(Key.of(TRACKED)))
                writer.close()
                client.close()
            }
        }

        test("carries push messages on a dedicated connection") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val dedicated = client.dedicated().value()
                dedicated.post(raw("SUBSCRIBE", "news")).value()
                val confirmation = dedicated.pushes.receive()
                confirmation.elements.size shouldBe CONFIRMATION_SIZE
                dedicated.close()
                client.close()
            }
        }
    }

    context("a replicated server").config(enabledIf = { Docker.isAvailable }) {
        test("serves reads from the replica") {
            coroutineScope {
                val servers = Servers.replicated
                val client = TestClients.plain(this, servers.primary, database = 0) {
                    replicas {
                        replica(servers.replica.host, servers.replica.port)
                        readFrom = ReadFrom.Replica
                    }
                }
                client.execute(set(key = "r", value = "1")).value()
                delay(1.seconds)
                client.execute(get("r")).value() shouldBe "1"
                client.execute(set(key = "r", value = "2")).value()
                client.close()
            }
        }
    }
})
