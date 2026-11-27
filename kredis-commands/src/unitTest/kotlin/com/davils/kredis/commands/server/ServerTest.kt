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
import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.entries
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.shouldBeRefused
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.commands.fixture.status
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.reply.Reply
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SECONDS: Long = 2
private const val MICROS: Long = 1
private const val NANOS: Long = 1_000
private const val TOO_MANY_MICROS: String = "1000000"
private const val DEFAULT_USER: String = "default"
private const val CONFIG: String = "CONFIG"
private const val CLIENT: String = "CLIENT"
private const val ACL: String = "ACL"
private const val MAX_MEMORY: String = "maxmemory"
private const val SECOND: String = "1000"
private const val WAITAOF: String = "WAITAOF"

class ServerTest : FunSpec({
    context("the server") {
        test("answers pings, echoes and sizes") {
            recorded(Server.ping(), status("PONG")) shouldBe Recorded(listOf("PING"), success("PONG"))
            recorded(Server.echo(VALUE_X), bulk(X)).result shouldBe success(VALUE_X)
            recorded(Server.databaseSize(), integer(1)).words shouldBe listOf("DBSIZE")
            recorded(Server.memoryUsage(KEY_A), NIL) shouldBe Recorded(listOf("MEMORY", "USAGE", A), success(null))
        }

        test("reports information from bulk and verbatim strings") {
            recorded(Server.info(), bulk("# Server")) shouldBe Recorded(listOf("INFO"), success("# Server"))
            recorded(Server.info("memory"), Reply.Verbatim(format = "txt", text = "# Memory")) shouldBe
                Recorded(listOf("INFO", "memory"), success("# Memory"))
        }

        test("knows its time and its last save") {
            recorded(Server.time(), elements(bulk("$SECONDS"), bulk("$MICROS"))).result shouldBe
                success(Instant.fromEpochSeconds(epochSeconds = SECONDS, nanosecondAdjustment = NANOS))
            recorded(Server.lastSave(), integer(SECONDS)).result shouldBe success(Instant.fromEpochSeconds(SECONDS))
        }

        test("refuses a time of the wrong shape") {
            recorded(Server.time(), integer(1)).shouldBeRefused()
            recorded(Server.time(), elements(bulk(X), bulk(ONE))).shouldBeRefused()
            recorded(Server.time(), elements(bulk(ONE), bulk(X))).shouldBeRefused()
            recorded(Server.time(), elements(bulk(ONE))).shouldBeRefused()
            recorded(Server.time(), elements(integer(1), bulk(ONE))).shouldBeRefused()
            recorded(Server.time(), elements(bulk(ONE), bulk(TOO_MANY_MICROS))).shouldBeRefused()
            recorded(Server.time(), elements(bulk(ONE), bulk("-1"))).shouldBeRefused()
        }

        test("flushes and configures") {
            recorded(Server.flushDatabase()).words shouldBe listOf("FLUSHDB", "SYNC")
            recorded(Server.flushDatabase(isAsynchronous = true)).words shouldBe listOf("FLUSHDB", "ASYNC")
            recorded(Server.configGet(Pattern.literal(MAX_MEMORY)), entries(bulk(MAX_MEMORY) to bulk(ZERO))) shouldBe
                Recorded(listOf(CONFIG, "GET", MAX_MEMORY), success(mapOf(MAX_MEMORY to ZERO)))
            recorded(Server.configSet(mapOf(MAX_MEMORY to ZERO))).words shouldBe listOf(CONFIG, "SET", MAX_MEMORY, ZERO)
        }
    }

    context("the connection") {
        test("knows its id, name, peers and user") {
            recorded(Connections.id(), integer(1)) shouldBe Recorded(listOf(CLIENT, "ID"), success(1L))
            recorded(Connections.name(), NIL) shouldBe Recorded(listOf(CLIENT, "GETNAME"), success(null))
            recorded(Connections.list(), bulk("id=1")).words shouldBe listOf(CLIENT, "LIST")
            recorded(Connections.user(), bulk(DEFAULT_USER)) shouldBe
                Recorded(listOf(ACL, "WHOAMI"), success(DEFAULT_USER))
            recorded(Connections.users(), elements(bulk(DEFAULT_USER))) shouldBe
                Recorded(listOf(ACL, "USERS"), success(listOf(DEFAULT_USER)))
        }
    }

    context("durability") {
        test("waits for replicas as a blocking command") {
            val wait = Durability.waitForReplicas(1, 1.seconds)

            recorded(wait, integer(1)) shouldBe Recorded(listOf("WAIT", ONE, SECOND), success(1L))
            wait.timeout shouldBe 1.seconds
            wait.command.safety shouldBe Safety.Unsafe
            Durability.waitForReplicas(1, Duration.INFINITE).timeout shouldBe null
        }

        test("waits for the append-only files of the server and its replicas") {
            val local = Durability.waitForAppendOnly(isLocal = true, replicas = 1, timeout = 1.seconds)
            val remote = Durability.waitForAppendOnly(isLocal = false, replicas = 1, timeout = Duration.ZERO)

            recorded(local, elements(integer(1), integer(1))) shouldBe
                Recorded(listOf(WAITAOF, ONE, ONE, SECOND), success(AppendOnlyAcknowledgement(local = 1, replicas = 1)))
            recorded(remote, elements(integer(0), integer(1))).words shouldBe listOf(WAITAOF, ZERO, ONE, ZERO)
            remote.timeout shouldBe null
        }

        test("refuses an acknowledgement of the wrong shape") {
            val wait = Durability.waitForAppendOnly(isLocal = true, replicas = 1, timeout = 1.seconds)

            recorded(wait, integer(1)).shouldBeRefused()
            recorded(wait, elements(bulk(X), integer(1))).shouldBeRefused()
            recorded(wait, elements(integer(1), bulk(X))).shouldBeRefused()
        }

        test("compares acknowledgements by their counts") {
            AppendOnlyAcknowledgement(
                local = 1,
                replicas = 1,
            ) shouldEqualOnly AppendOnlyAcknowledgement(local = 1, replicas = 1)
            AppendOnlyAcknowledgement(local = 1, replicas = 1) shouldDifferFrom listOf(
                AppendOnlyAcknowledgement(local = 0, replicas = 1),
                AppendOnlyAcknowledgement(local = 1, replicas = 2),
            )
        }
    }
})
