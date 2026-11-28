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

package com.davils.kredis.core.internal.pool

import com.davils.kontinuity.core.environment
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.configurationOf
import com.davils.kredis.core.fixture.value
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.connection.ConnectionFactory
import com.davils.kredis.core.internal.connection.ConnectionObserver
import com.davils.kredis.core.internal.connection.ConnectionWiring
import com.davils.kredis.core.internal.connection.Recorder
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.resilience.Guards
import com.davils.kredis.core.pool.HealthCheck
import com.davils.kredis.core.reply.Reply
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private fun silent(): ConnectionObserver = object : ConnectionObserver {
    override fun opened(node: String, connection: Long, info: ServerInfo, duration: Duration) = Unit

    override fun failed(node: String, failure: ClientFailure, duration: Duration) = Unit

    override fun reauthenticationFailed(node: String, connection: Long, failure: ClientFailure) = Unit
}

private suspend fun ConnectionPool.lent(): PooledConnection {
    val outcome = borrow()
    return outcome.value().shouldNotBeNull()
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
private fun TestScope.poolOf(transport: ScriptedTransport, configure: ClientBuilder.() -> Unit = {}): ConnectionPool {
    val configuration = configurationOf(testScheduler.timeSource) {
        resilience { attempts = 1 }
        configure()
    }
    val resilience = environment {
        timeSource = testScheduler.timeSource
        scope(backgroundScope)
    }
    val factory = ConnectionFactory(
        configuration = configuration,
        address = configuration.endpoint.address,
        transport = transport,
        scope = backgroundScope,
        guard = Guards(configuration, resilience).connect,
        wiring = ConnectionWiring(resolver = { emptyList() }, listener = Recorder(), observer = silent()),
    )
    return ConnectionPool(configuration.pool, factory, testScheduler.timeSource)
}

private const val REPLACED: Int = 3

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionPoolTest : FunSpec({
    context("a pool").config(coroutineTestScope = true) {
        test("lends nothing once it is closed, however often it is closed") {
            val pool = poolOf(ScriptedTransport(ScriptedServer()))
            pool.close()
            pool.close()
            pool.borrow() shouldBe Outcome.Failure(ClientFailure.Closed)
        }

        test("keeps a connection it maintains away from borrowers") {
            val transport = ScriptedTransport(ScriptedServer())
            val pool = poolOf(transport)
            val first = pool.lent()
            pool.release(first, isReusable = true)
            val gate = CompletableDeferred<Unit>()
            val held: suspend (Connection) -> Long = { connection ->
                gate.await()
                connection.id
            }
            val maintained = async { pool.maintained(held) }
            testScheduler.runCurrent()
            val borrowed = pool.lent()
            borrowed.connection.id shouldNotBe first.connection.id
            gate.complete(Unit)
            maintained.await() shouldBe listOf(first.connection.id)
            pool.release(borrowed, isReusable = true)
            pool.idleCount shouldBe 2
        }

        test("leaves out a connection that still waits for a reply and one it has no permit for") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "GET" } }
            val transport = ScriptedTransport(server)
            val pool = poolOf(transport) { pool { maxSize = 1 } }
            val pooled = pool.lent()
            val waiting = async { pooled.connection.single(Frame.of("GET", "a")) }
            testScheduler.runCurrent()
            pool.release(pooled, isReusable = true)
            pool.maintained { connection -> connection.id } shouldBe emptyList()
            transport.channels.single().send(Reply.Nil)
            waiting.await() shouldBe Outcome.Success(Reply.Nil)
            val again = pool.lent()
            pool.maintained { connection -> connection.id } shouldBe emptyList()
            pool.release(again, isReusable = false)
        }

        test("closes the connections it lent when it closes") {
            val transport = ScriptedTransport(ScriptedServer())
            val pool = poolOf(transport)
            val pooled = pool.lent()
            pool.close()
            pooled.connection.failure shouldBe ClientFailure.Closed
            transport.channels.single().isClosed shouldBe true
            pool.release(pooled, isReusable = true)
            pool.size shouldBe 0
        }

        test("closes a connection that comes back after the pool closed") {
            val transport = ScriptedTransport(ScriptedServer())
            val pool = poolOf(transport)
            val pooled = pool.lent()
            pool.inUse shouldBe 1
            pool.close()
            pool.release(pooled, isReusable = true)
            transport.channels.single().isClosed shouldBe true
            pool.size shouldBe 0
            pool.inUse shouldBe 0
        }

        test("keeps the idle minimum only up to its size") {
            val transport = ScriptedTransport(ScriptedServer())
            val pool = poolOf(transport) {
                pool {
                    maxSize = 2
                    minIdle = 2
                }
            }
            pool.lent()
            pool.maintain()
            pool.size shouldBe 2
            pool.idleCount shouldBe 1
            transport.channels.size shouldBe 2
        }

        test("stops keeping the idle minimum when it cannot open a connection") {
            val refusal = ClientFailure.Connection(Phase.Connect)
            val transport = ScriptedTransport(ScriptedServer(), failures = listOf(refusal))
            val pool = poolOf(transport) { pool { minIdle = 1 } }
            pool.maintain()
            pool.idleCount shouldBe 0
            pool.size shouldBe 0
            transport.requests.size shouldBe 1
        }

        test("keeps the idle minimum no more once it is closed") {
            val transport = ScriptedTransport(ScriptedServer())
            val pool = poolOf(transport) { pool { minIdle = 1 } }
            pool.close()
            pool.maintain()
            transport.requests.size shouldBe 0
        }

        test("replaces an idle connection that broke or grew too old") {
            val transport = ScriptedTransport(ScriptedServer())
            val pool = poolOf(transport) {
                pool {
                    maxAge = 1.minutes
                    healthCheck = HealthCheck.Never
                }
                connection { heartbeat { isEnabled = false } }
            }
            pool.release(pool.lent(), isReusable = true)
            transport.channels.single().hangUp()
            testScheduler.runCurrent()
            pool.release(pool.lent(), isReusable = true)
            transport.channels.size shouldBe 2
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            pool.lent()
            transport.channels.size shouldBe REPLACED
            transport.channels[1].isClosed shouldBe true
        }

        test("lends no connection whose ping cannot be written") {
            val server = ScriptedServer(refused = { command -> command.first() == "PING" })
            val transport = ScriptedTransport(server)
            val pool = poolOf(transport) { pool { healthCheck = HealthCheck.Always } }
            pool.release(pool.lent(), isReusable = true)
            pool.lent()
            transport.channels.size shouldBe 2
            transport.channels.first().isClosed shouldBe true
        }

        test("closes a connection whose ping is not answered before the loan runs out of time") {
            val server = ScriptedServer { command -> emptyList<Nothing>().takeIf { command.first() == "PING" } }
            val transport = ScriptedTransport(server)
            val pool = poolOf(transport) {
                pool {
                    healthCheck = HealthCheck.Always
                    borrowTimeout = 1.seconds
                }
            }
            pool.release(pool.lent(), isReusable = true)
            pool.borrow() shouldBe Outcome.Failure(ClientFailure.Timeout(1.seconds, Phase.Admission))
            transport.channels.single().isClosed shouldBe true
            pool.size shouldBe 0
            pool.inUse shouldBe 0
        }
    }
})
