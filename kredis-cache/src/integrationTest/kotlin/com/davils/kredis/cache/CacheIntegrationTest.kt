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
import com.davils.kredis.cache.fixture.ORDERS
import com.davils.kredis.cache.fixture.Order
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private val OPEN: Order = Order(id = 1, state = "open")
private val PAID: Order = Order(id = 1, state = "paid")
private const val ORDER_COUNT: Int = 1_200

class CacheIntegrationTest : FunSpec({
    context("a cache in Redis").config(enabledIf = { Docker.isAvailable }) {
        test("hears through client tracking when another process changes an entry") {
            coroutineScope {
                val reader = TestClients.plain(this, Servers.plain) { tracking { isEnabled = true } }
                val shared = reader.configuration.endpoint.database
                val writer = TestClients.plain(this, Servers.plain, database = shared)
                val listening = CoroutineScope(coroutineContext + Job())
                val near = cache(reader, listening) { nearCache { isEnabled = true } }
                val far = cache(writer, listening)
                val key = ORDERS.key("1")
                far.put(key, OPEN, 1.minutes) shouldBe Outcome.Success(Unit)
                near.get(key) shouldBe Outcome.Success(OPEN)
                near.get(key) shouldBe Outcome.Success(OPEN)
                far.put(key, PAID, 1.minutes) shouldBe Outcome.Success(Unit)
                delay(200.milliseconds)
                near.get(key) shouldBe Outcome.Success(PAID)
                listening.cancel()
                writer.close()
                reader.close()
            }
        }

        test("reads through the primary and hears a change while the client reads from a replica") {
            coroutineScope {
                val servers = Servers.replicated
                val reader = TestClients.plain(this, servers.primary, database = 0) {
                    tracking { isEnabled = true }
                    replicas {
                        replica(servers.replica.host, servers.replica.port)
                        readFrom = ReadFrom.Replica
                    }
                }
                val writer = TestClients.plain(this, servers.primary, database = 0)
                val listening = CoroutineScope(coroutineContext + Job())
                val near = cache(reader, listening) { nearCache { isEnabled = true } }
                val far = cache(writer, listening)
                val key = ORDERS.key(UUID.randomUUID().toString())
                far.put(key, OPEN, 1.minutes) shouldBe Outcome.Success(Unit)
                near.get(key) shouldBe Outcome.Success(OPEN)
                far.put(key, PAID, 1.minutes) shouldBe Outcome.Success(Unit)
                delay(500.milliseconds)
                near.get(key) shouldBe Outcome.Success(PAID)
                listening.cancel()
                writer.close()
                reader.close()
            }
        }

        test("forgets a namespace with more keys than one scan returns") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val tenant = cache(client, CoroutineScope(coroutineContext + Job())).forTenant(Tenant.parse("acme"))
                repeat(ORDER_COUNT) { index -> tenant.put(ORDERS.key("$index"), OPEN, 1.minutes) }
                tenant.invalidateAll(ORDERS) shouldBe Outcome.Success(Unit)
                tenant.get(ORDERS.key("7")) shouldBe Outcome.Success(null)
                client.close()
            }
        }
    }
})
