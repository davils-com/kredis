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

package com.davils.kredis.scripting

import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.scripting.fixture.connected
import com.davils.kredis.scripting.fixture.failsWith
import com.davils.kredis.scripting.fixture.protocols
import com.davils.kredis.scripting.fixture.unique
import com.davils.kredis.scripting.fixture.value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val KEY: String = "script"
private const val STATUS: String = "FINE"
private const val FIELD: String = "field"
private const val SCORE: Double = 2.5
private const val THREE: Long = 3

private const val TEXT_WORD: String = "text"

private val TEXT: Value = Value.of(TEXT_WORD)

private val counter = Script("return redis.call('INCR', KEYS[1])", Decoders.integer)
private val writer = Script("return redis.call('SET', KEYS[1], ARGV[1])", Decoders.ok)
private val reader = Script("return redis.call('GET', KEYS[1])", Decoders.nullable(Decoders.text), isReadOnly = true)
private val sneaky = Script("return redis.call('DEL', KEYS[1])", Decoders.integer, isReadOnly = true)
private val table = Script("return {1, 2, 3}", Decoders.list(Decoders.integer))
private val nothing = Script("return nil", Decoders.nullable(Decoders.text))
private val status = Script("return redis.status_reply('$STATUS')", Decoders.status)
private val truth = Script("return true", Decoders.boolean)
private val failing = Script("return redis.error_reply('ERR refused')", Decoders.unit)
private val filler = Script(
    "redis.call('HSET', KEYS[1], '$FIELD', ARGV[1]); return redis.call('ZADD', KEYS[2], ARGV[2], ARGV[1])",
    Decoders.integer,
)
private val hash = Script(
    "redis.setresp(3); return redis.call('HGETALL', KEYS[1])",
    Decoders.map(Decoders.text, Decoders.text),
    isReadOnly = true,
)
private val score = Script(
    "redis.setresp(3); return redis.call('ZSCORE', KEYS[1], ARGV[1])",
    Decoders.decimal,
    isReadOnly = true,
)

class ScriptsIntegrationTest : FunSpec({
    context("Lua scripts through their digest").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("falls back to the source after the server flushed its scripts over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val keys = listOf(key)
                    client.execute(Scripts.flush()).value()
                    client.execute(Scripts.exist(listOf(counter))).value() shouldBe listOf(false)
                    client.execute(Scripts.evaluateCached(counter, keys)) failsWith ErrorCode.NoScript
                    client.evaluate(counter, keys).value() shouldBe 1L
                    client.execute(Scripts.exist(listOf(counter, table))).value() shouldBe listOf(true, false)
                    client.execute(Scripts.evaluateCached(counter, keys)).value() shouldBe 2L
                    client.execute(Scripts.load(counter)).value() shouldBe counter.digest()
                    client.execute(Scripts.flush()).value()
                    client.evaluate(counter, keys).value() shouldBe THREE
                    client.execute(Scripts.evaluate(counter, keys)).value() shouldBe THREE + 1
                }
            }

            test("runs read-only scripts and refuses their writes over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.evaluate(writer, listOf(key), listOf(TEXT)).value()
                    client.evaluate(reader, listOf(key)).value() shouldBe TEXT_WORD
                    client.evaluate(reader, listOf(unique(KEY))).value() shouldBe null
                    client.execute(Scripts.evaluate(reader, listOf(key))).value() shouldBe TEXT_WORD
                    client.evaluate(sneaky, listOf(key)) failsWith ErrorCode.Generic
                    client.evaluate(reader, listOf(key)).value() shouldBe TEXT_WORD
                }
            }

            test("decodes the replies of scripts in every shape over $protocol") {
                connected(protocol) { client ->
                    client.evaluate(table).value() shouldBe listOf(1L, 2L, THREE)
                    client.evaluate(nothing).value() shouldBe null
                    client.evaluate(status).value() shouldBe STATUS
                    client.evaluate(truth).value() shouldBe true
                    client.evaluate(failing) failsWith ErrorCode.Generic
                    val fields = unique(KEY)
                    val scores = unique(KEY)
                    val arguments = listOf(TEXT, Value.of("$SCORE"))
                    client.evaluate(filler, listOf(fields, scores), arguments).value() shouldBe 1L
                    client.evaluate(hash, listOf(fields)).value() shouldBe mapOf(FIELD to TEXT_WORD)
                    client.evaluate(score, listOf(scores), listOf(TEXT)).value() shouldBe SCORE
                }
            }
        }
    }
})
