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

package com.davils.kredis.commands.server

import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.Strings
import com.davils.kredis.commands.fixture.blocked
import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.failsWith
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val KEY: String = "server"
private const val PONG: String = "PONG"
private const val VERSION: String = "redis_version"
private const val SERVER_SECTION: String = "server"
private const val SLOWLOG: String = "slowlog-max-len"
private const val SLOWLOG_LENGTH: String = "129"
private const val APPEND_ONLY: String = "appendonly"
private const val YES: String = "yes"
private const val NO: String = "no"
private const val DEFAULT_USER: String = "default"

private val PAYLOAD: Value = Value.of("payload")
private val SHORT = 100.milliseconds

class ServerIntegrationTest : FunSpec({
    context("server and connection commands").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("answers pings, echoes and reports about itself over $protocol") {
                connected(protocol) { client ->
                    client.execute(Server.ping()).value() shouldBe PONG
                    client.execute(Server.echo(PAYLOAD)).value() shouldBe PAYLOAD
                    client.execute(Server.info(SERVER_SECTION)).value() shouldContain VERSION
                    client.execute(Server.info()).value() shouldContain VERSION
                    val now = Clock.System.now()
                    val time = client.execute(Server.time()).value()
                    (time - now).absoluteValue shouldBeLessThan 1.minutes
                    client.execute(Server.lastSave()).value() shouldBeGreaterThan Instant.fromEpochSeconds(0)
                }
            }

            test("reads and writes its configuration over $protocol") {
                connected(protocol) { client ->
                    val pattern = Pattern.literal(SLOWLOG)
                    val previous = client.execute(Server.configGet(pattern)).value()
                    previous.keys shouldBe setOf(SLOWLOG)
                    client.execute(Server.configSet(mapOf(SLOWLOG to SLOWLOG_LENGTH))).value()
                    client.execute(Server.configGet(pattern)).value() shouldBe mapOf(SLOWLOG to SLOWLOG_LENGTH)
                    client.execute(Server.configSet(previous)).value()
                    client.execute(Server.configGet(Pattern.glob("slowlog-*"))).value().keys shouldContain SLOWLOG
                }
            }

            test("sizes, measures and flushes its database over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Server.flushDatabase()).value()
                    client.execute(Strings.set(key, PAYLOAD)).value()
                    client.execute(Server.databaseSize()).value() shouldBe 1L
                    val usage = client.execute(Server.memoryUsage(key)).value()
                    usage.shouldNotBeNull() shouldBeGreaterThan 0L
                    client.execute(Server.memoryUsage(unique(KEY))).value() shouldBe null
                    client.execute(Server.flushDatabase(isAsynchronous = true)).value()
                    client.execute(Strings.set(key, PAYLOAD)).value()
                    client.execute(Server.flushDatabase()).value()
                    client.execute(Server.databaseSize()).value() shouldBe 0L
                }
            }

            test("describes its connection over $protocol") {
                connected(protocol) { client ->
                    client.execute(Connections.id()).value() shouldBeGreaterThan 0L
                    val name = client.configuration.name
                    client.execute(Connections.name()).value() shouldBe name
                    client.execute(Connections.list()).value() shouldContain "name=$name"
                    client.execute(Connections.user()).value() shouldBe DEFAULT_USER
                    client.execute(Connections.users()).value() shouldContain DEFAULT_USER
                }
            }

            test("waits for replicas and the append-only file of a single server over $protocol") {
                connected(protocol) { client ->
                    client.execute(Strings.set(unique(KEY), PAYLOAD)).value()
                    client.blocked(Durability.waitForReplicas(replicas = 0, timeout = SHORT)) shouldBe 0L
                    val replicas = Durability.waitForAppendOnly(isLocal = false, replicas = 0, timeout = SHORT)
                    client.blocked(replicas) shouldBe AppendOnlyAcknowledgement(local = 0, replicas = 0)
                    val local = Durability.waitForAppendOnly(isLocal = true, replicas = 0, timeout = SHORT)
                    val refused = client.exclusive { block(local) }.value()
                    refused.failsWith<ClientFailure.Server>()
                }
            }

            test("waits for a replica and the append-only files of a replicated server over $protocol") {
                connected(protocol, server = Servers.replicated.primary) { client ->
                    client.execute(Server.configSet(mapOf(APPEND_ONLY to YES))).value()
                    client.execute(Strings.set(unique(KEY), PAYLOAD)).value()
                    client.blocked(Durability.waitForReplicas(replicas = 1, timeout = 5.seconds)) shouldBe 1L
                    val both = Durability.waitForAppendOnly(isLocal = true, replicas = 1, timeout = 5.seconds)
                    client.blocked(both) shouldBe AppendOnlyAcknowledgement(local = 1, replicas = 1)
                    client.execute(Server.configSet(mapOf(APPEND_ONLY to NO))).value()
                }
            }
        }
    }
})
