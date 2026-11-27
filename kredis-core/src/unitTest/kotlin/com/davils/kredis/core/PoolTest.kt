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

package com.davils.kredis.core

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.Store
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.pool.HealthCheck
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private fun storeServer(): ScriptedServer {
    val store = Store()
    return ScriptedServer(responder = store::answer)
}

private const val ATTEMPTS: Int = 3

@OptIn(ExperimentalCoroutinesApi::class)
class PoolTest : FunSpec({
    context("the pool").config(coroutineTestScope = true) {
        test("lends one connection after the other and keeps it for the next loan") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) { pool { healthCheck = HealthCheck.Never } }
            client.exclusive { execute(get("a")) }
            client.exclusive { execute(get("a")) }
            transport.channels.size shouldBe 1
        }

        test("waits for a connection only as long as it may") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) {
                pool {
                    maxSize = 1
                    borrowTimeout = 1.seconds
                }
            }
            val holder = async { client.exclusive { awaitCancellation() } }
            yield()
            client.exclusive { 1 } shouldBe Outcome.Failure(ClientFailure.Timeout(1.seconds, Phase.Admission))
            holder.cancel()
        }

        test("pings an idle connection before it lends it and replaces a dead one") {
            val server = ScriptedServer { command -> listOf(error("ERR down")).takeIf { command.first() == "PING" } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) { pool { healthCheck = HealthCheck.Always } }
            client.exclusive { 1 }
            client.exclusive { 1 }
            transport.channels.size shouldBe 2
            server.names.count { name -> name == "PING" } shouldBe 1
        }

        test("pings only a connection that was idle for long when asked to") {
            val server = storeServer()
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                pool {
                    healthCheck = HealthCheck.WhenIdle
                    healthCheckAfter = 1.seconds
                }
            }
            client.exclusive { 1 }
            client.exclusive { 1 }
            server.names.count { name -> name == "PING" } shouldBe 0
            testScheduler.advanceTimeBy(2.seconds)
            client.exclusive { 1 }
            server.names.count { name -> name == "PING" } shouldBe 1
        }

        test("closes connections that grew old or idle and keeps the idle minimum") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) {
                pool {
                    minIdle = 1
                    maxIdle = 2.minutes
                    evictionInterval = 1.minutes
                    healthCheck = HealthCheck.Never
                }
                connection { heartbeat { isEnabled = false } }
            }
            testScheduler.advanceTimeBy(1.minutes + 1.seconds)
            transport.channels.size shouldBe 1
            testScheduler.advanceTimeBy(3.minutes)
            transport.channels.size shouldBe 2
            transport.channels.first().isClosed shouldBe true
            client.close()
            client.exclusive { 1 } shouldBe Outcome.Failure(ClientFailure.Closed)
        }

        test("reports a connection it cannot open") {
            val failures = List(ATTEMPTS) { ClientFailure.Connection(Phase.Connect) }
            val transport = ScriptedTransport(storeServer(), failures = failures)
            val client = clientOf(transport) { resilience { attempts = 1 } }
            client.transaction { 1 } shouldBe Outcome.Failure(ClientFailure.Connection(Phase.Connect))
        }
    }
})
