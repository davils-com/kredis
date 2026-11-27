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

package com.davils.kredis.commands

import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.commands.fixture.valuesOf
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val KEY: String = "hll"
private const val THREE: Long = 3
private const val FOUR: Long = 4

class HyperLogLogsIntegrationTest : FunSpec({
    context("HyperLogLog").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("adds, counts and merges estimates over $protocol") {
                connected(protocol) { client ->
                    val first = unique(KEY)
                    val second = unique(KEY)
                    val target = unique(KEY)
                    client.execute(HyperLogLogs.add(first, valuesOf("a", "b", "c", "a"))).value() shouldBe true
                    client.execute(HyperLogLogs.add(first, valuesOf("a", "b"))).value() shouldBe false
                    client.execute(HyperLogLogs.add(second, valuesOf("c", "d"))).value() shouldBe true
                    client.execute(HyperLogLogs.count(listOf(first))).value() shouldBe THREE
                    client.execute(HyperLogLogs.count(listOf(first, second))).value() shouldBe FOUR
                    client.execute(HyperLogLogs.count(listOf(unique(KEY)))).value() shouldBe 0L
                    client.execute(HyperLogLogs.merge(target, listOf(first, second))).value()
                    client.execute(HyperLogLogs.count(listOf(target))).value() shouldBe FOUR
                }
            }
        }
    }
})
