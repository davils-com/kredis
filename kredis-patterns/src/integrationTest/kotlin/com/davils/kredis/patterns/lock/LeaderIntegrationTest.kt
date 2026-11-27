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

package com.davils.kredis.patterns.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private fun Outcome<StateFlow<Leadership>, *>.state(): StateFlow<Leadership> =
    shouldBeInstanceOf<Outcome.Success<StateFlow<Leadership>>>().value

private suspend fun StateFlow<Leadership>.leading(): Leadership.Leading =
    withTimeout(20.seconds) { first { leadership -> leadership is Leadership.Leading } } as Leadership.Leading

class LeaderIntegrationTest : FunSpec({
    context("an election").config(enabledIf = { Docker.isAvailable }) {
        test("fails over to another process when the client of the leader dies") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val electing = CoroutineScope(coroutineContext + Job())
                val name = "scheduler-${UUID.randomUUID()}"
                val options: ElectionOptionsBuilder.() -> Unit = {
                    retry = 100.milliseconds
                    maxRetry = 1.seconds
                }
                val leader = locks(first) { leaseTime = 2.seconds }
                val one = leader.leader(name, electing, options).state()
                val leading = one.leading()
                val follower = locks(second) { leaseTime = 2.seconds }
                val two = follower.leader(name, electing, options).state()
                withTimeout(10.seconds) { two.first { leadership -> leadership == Leadership.Following } }

                first.close()

                val successor = two.leading()
                successor.fencingToken shouldBeGreaterThan leading.fencingToken
                withTimeout(10.seconds) { one.first { leadership -> leadership == Leadership.Lost } }
                electing.cancel()
                withTimeout(10.seconds) { two.first { leadership -> leadership == Leadership.Lost } }
                second.close()
            }
        }

        test("hands the lock on at once when the leader resigns") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val name = "scheduler-${UUID.randomUUID()}"
                val resigning = CoroutineScope(coroutineContext + Job())
                val staying = CoroutineScope(coroutineContext + Job())
                val locks = locks(client) { leaseTime = 30.seconds }
                val one = locks.leader(name, resigning).state()
                one.leading()
                val two = locks.leader(name, staying) { maxRetry = 2.seconds }.state()

                resigning.cancel()

                two.leading().fencingToken shouldBe 2
                one.value shouldBe Leadership.Lost
                staying.cancel()
                client.close()
            }
        }
    }
})
