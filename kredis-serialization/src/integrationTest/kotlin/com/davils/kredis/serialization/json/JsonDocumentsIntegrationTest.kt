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

package com.davils.kredis.serialization.json

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val KEY: Key = Key.of("order:1")
private val NAMES: Key = Key.of("names:1")
private val ITEMS: JsonPath = JsonPath.parse("$.items")
private const val TOTAL: Double = 9.5

class JsonDocumentsIntegrationTest : FunSpec({
    context("the JSON documents of Redis").config(enabledIf = { Docker.isAvailable }) {
        test("store, change and read a document") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val documents = JsonDocuments()
                val order = Order(id = 1, total = TOTAL, items = listOf("book"))
                client.execute(documents.set(KEY, order)) shouldBe Outcome.Success(true)
                val append = documents.appendToArray(
                    key = KEY,
                    path = ITEMS,
                    values = listOf("pen"),
                    serializer = String.serializer(),
                )
                client.execute(append) shouldBe
                    Outcome.Success(listOf(2L))
                client.execute(documents.get<Order>(KEY)) shouldBe
                    Outcome.Success(listOf(order.copy(items = listOf("book", "pen"))))
                client.execute(documents.type(KEY)) shouldBe Outcome.Success(listOf(JsonType.Object))
                client.execute(documents.delete(KEY)) shouldBe Outcome.Success(1L)
                client.close()
            }
        }

        test("select exactly the member a name from input names") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val documents = JsonDocuments()
                val names = listOf("*", "..", "']", "'", "\"", "\\", "\\'", "a']['b", "a'].*..b[?(@)]", "a", "b")
                val document = buildJsonObject {
                    names.forEachIndexed { position, name -> put(name, position) }
                    put("x", buildJsonObject { put("a", -1) })
                }
                client.execute(documents.set(NAMES, document, JsonObject.serializer())) shouldBe Outcome.Success(true)
                names.forEachIndexed { position, name ->
                    val path = JsonPath.ROOT.child(name)
                    client.execute(documents.get(NAMES, Int.serializer(), path)) shouldBe
                        Outcome.Success(listOf(position))
                }
                val items = JsonPath.ROOT.child("x").child("a")
                client.execute(documents.get(NAMES, Int.serializer(), items)) shouldBe Outcome.Success(listOf(-1))
                client.execute(documents.delete(NAMES)) shouldBe Outcome.Success(1L)
                client.close()
            }
        }
    }
})
