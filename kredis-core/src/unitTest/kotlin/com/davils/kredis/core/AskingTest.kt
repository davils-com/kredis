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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.set
import com.davils.kredis.core.reply.Decoders
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

private const val ASKING: String = "ASKING"
private const val GET: String = "GET"
private const val KEY: String = "migrating"
private const val VALUE: String = "value"
private const val CALLS: Int = 16

private fun answering(): ScriptedServer = ScriptedServer { command ->
    listOf(bulk(VALUE)).takeIf { command.first() == GET }
}

@OptIn(DavilsInternal::class, ExperimentalCoroutinesApi::class)
class AskingTest : FunSpec({
    context("asking").config(coroutineTestScope = true) {
        test("writes ASKING right before the command and hands back the reply of the command") {
            val server = answering()
            val client = clientOf(ScriptedTransport(server))
            client.asking(get(KEY)) shouldBe Outcome.Success(VALUE)
            server.commands.takeLast(2) shouldBe listOf(listOf(ASKING), listOf(GET, KEY))
        }

        test("lets no other command of the shared connection between ASKING and its command") {
            val server = answering()
            val client = clientOf(ScriptedTransport(server))
            val asking = List(CALLS / 2) { async { client.asking(get(KEY)) } }
            val others = List(CALLS / 2) { async { client.execute(set(key = "other", value = VALUE)) } }
            asking.awaitAll()
            others.awaitAll()
            val commands = server.commands
            val asked = commands.indices.filter { index -> commands[index] == listOf(ASKING) }
            asked.size shouldBe CALLS / 2
            val following = asked.map { index -> commands[index + 1] }
            following.distinct() shouldBe listOf(listOf(GET, KEY))
        }

        test("fails with the error the server answers to ASKING") {
            val server = ScriptedServer { command ->
                listOf(error("ERR unknown command 'ASKING'")).takeIf { command.first() == ASKING }
            }
            val client = clientOf(ScriptedTransport(server)) { resilience { attempts = 1 } }
            client.asking(get(KEY)).failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Generic
        }

        test("hands back the error of the command") {
            val server = ScriptedServer { command ->
                listOf(error("MOVED 3999 127.0.0.1:6381")).takeIf { command.first() == GET }
            }
            val client = clientOf(ScriptedTransport(server)) { resilience { attempts = 1 } }
            client.asking(get(KEY)).failsWith<ClientFailure.Server>().code shouldBe ErrorCode.Moved
        }

        test("refuses what a shared connection refuses, before anything is written") {
            val server = ScriptedServer()
            val client = clientOf(ScriptedTransport(server))
            val subscribe = command("SUBSCRIBE", Decoders.ok, Safety.Idempotent)
            client.asking(subscribe) shouldBe
                Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.StatefulCommand))
            server.names shouldNotContain ASKING
        }

        test("fails once the client is closed") {
            val client = clientOf(ScriptedTransport(ScriptedServer()))
            client.close()
            client.asking(get(KEY)) shouldBe Outcome.Failure(ClientFailure.Closed)
        }
    }
})
