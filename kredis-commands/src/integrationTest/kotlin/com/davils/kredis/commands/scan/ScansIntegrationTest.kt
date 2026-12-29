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

package com.davils.kredis.commands.scan

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.commands.Hashes
import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.Sets
import com.davils.kredis.commands.Strings
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.commands.server.Server
import com.davils.kredis.commands.sortedset.Scored
import com.davils.kredis.commands.sortedset.SortedSets
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList

private const val KEY: String = "scan"
private const val ITEMS: Int = 300
private const val PAGE: Long = 10
private const val MEMBER: String = "member"
private const val MATCHED: String = "member-1"

private val PAYLOAD: Value = Value.of("payload")
private val items: List<Int> = (0 until ITEMS).toList()

private fun memberOf(index: Int): Value = Value.of("$MEMBER-$index")

private suspend fun <T> Flow<Outcome<T, ClientFailure>>.collected(): List<T> {
    val outcomes = toList()
    return outcomes.map { outcome -> outcome.value() }
}

private suspend fun <T> Flow<Outcome<T, ClientFailure>>.found(): Set<T> {
    val elements = collected()
    return elements.toSet()
}

class ScansIntegrationTest : FunSpec({
    context("scans as flows").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("scans keys by pattern and type across pages over $protocol") {
                connected(protocol) { client ->
                    client.execute(Server.flushDatabase()).value()
                    val prefix = unique(KEY)
                    val keys = items.map { index -> Key.of("${prefix.text}:$index") }
                    client.execute(Strings.setMany(keys.associateWith { PAYLOAD })).value()
                    val set = Key.of("${prefix.text}:set")
                    client.execute(Sets.add(set, listOf(PAYLOAD))).value()
                    val prefixed = Pattern.prefix("${prefix.text}:")
                    val paged = Scans.keys(client, pattern = prefixed, count = PAGE)
                    paged.found() shouldContainExactlyInAnyOrder keys + set
                    val typed = Scans.keys(commands = client, pattern = prefixed, count = PAGE, type = ScanType.Set)
                    typed.collected() shouldBe listOf(set)
                    Scans.keys(client, pattern = prefixed, type = ScanType.Stream).collected() shouldBe emptyList()
                    Scans.keys(client).found() shouldContainExactlyInAnyOrder keys + set
                }
            }

            test("scans the fields of a hash over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val fields = items.associate { index -> memberOf(index) to Value.of("$index") }
                    client.execute(Hashes.set(key, fields)).value()
                    Scans.hash(client, key, count = PAGE).found() shouldContainExactlyInAnyOrder fields.toList()
                    val matched = Scans.hash(client, key, pattern = Pattern.literal(MATCHED)).found()
                    matched shouldBe setOf(Value.of(MATCHED) to Value.of("1"))
                    Scans.hash(client, unique(KEY)).collected() shouldBe emptyList()
                }
            }

            test("scans the members of a set over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val members = items.map(::memberOf)
                    client.execute(Sets.add(key, members)).value()
                    Scans.set(client, key, count = PAGE).found() shouldContainExactlyInAnyOrder members
                    val matched = Scans.set(client, key, pattern = Pattern.literal(MATCHED)).found()
                    matched shouldBe setOf(Value.of(MATCHED))
                }
            }

            test("scans the members of a sorted set with their scores over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val scored = items.associate { index -> memberOf(index) to index.toDouble() }
                    client.execute(SortedSets.add(key, scored)).value()
                    val expected = scored.map { (member, score) -> Scored(member, score) }
                    Scans.sortedSet(client, key, count = PAGE).found() shouldContainExactlyInAnyOrder expected
                    val matched = Scans.sortedSet(client, key, pattern = Pattern.literal(MATCHED)).found()
                    matched shouldBe setOf(Scored(Value.of(MATCHED), 1.0))
                    val small = unique(KEY)
                    client.execute(SortedSets.add(small, mapOf(PAYLOAD to 1.0))).value()
                    Scans.sortedSet(client, small).collected() shouldBe listOf(Scored(PAYLOAD, 1.0))
                }
            }
        }
    }
})
