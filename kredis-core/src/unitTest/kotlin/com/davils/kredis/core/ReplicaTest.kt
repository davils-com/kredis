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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.elements
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.incr
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Reply
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration.Companion.seconds

private const val PORT: Long = 6379L

private fun roleOf(state: String): Reply =
    elements(bulk("slave"), bulk("primary"), integer(PORT), bulk(state), integer(1))

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalAtomicApi::class)
class ReplicaTest : FunSpec({
    context("replicas").config(coroutineTestScope = true) {
        test("stop serving while their link to the primary is down and serve again once it is up") {
            val state = AtomicReference("connect")
            val server = ScriptedServer { command ->
                val name = command.first()
                listOf(roleOf(state.load())).takeIf { name == "ROLE" } ?: listOf(Reply.Nil).takeIf { name == "GET" }
            }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                replicas {
                    replica("replica-1")
                    replica("replica-2")
                    readFrom = ReadFrom.PreferReplica
                }
            }
            client.execute(get("a")) shouldBe Outcome.Success(null)
            testScheduler.advanceTimeBy(11.seconds)
            client.check().status shouldBe HealthStatus.Degraded
            state.store("connected")
            testScheduler.advanceTimeBy(11.seconds)
            client.check().status shouldBe HealthStatus.Up
            client.execute(get("a")) shouldBe Outcome.Success(null)
            client.execute(get("a")) shouldBe Outcome.Success(null)
        }

        test("serve no writes") {
            val transport = ScriptedTransport(ScriptedServer())
            val client = clientOf(transport) {
                replicas {
                    replica("replica-1")
                    readFrom = ReadFrom.Replica
                }
            }
            client.execute(incr("a"))
            val request = transport.requests.single()
            request.address.toString() shouldBe "localhost:6379"
        }
    }
})
