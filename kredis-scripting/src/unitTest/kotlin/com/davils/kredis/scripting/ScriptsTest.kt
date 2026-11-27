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

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.scripting.fixture.OK
import com.davils.kredis.scripting.fixture.bulk
import com.davils.kredis.scripting.fixture.elements
import com.davils.kredis.scripting.fixture.error
import com.davils.kredis.scripting.fixture.failedWith
import com.davils.kredis.scripting.fixture.integer
import com.davils.kredis.scripting.fixture.names
import com.davils.kredis.scripting.fixture.sent
import com.davils.kredis.scripting.fixture.succeeded
import com.davils.kredis.scripting.fixture.texts
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain

private const val SOURCE: String = "return 1"
private const val OTHER_SOURCE: String = "return 2"
private const val DIGEST: String = "e0e1f9fabfc9d4800c877a703b823ac0578ff8db"
private const val SCRIPT: String = "SCRIPT"
private const val EVALSHA: String = "EVALSHA"
private const val KEY: String = "k"
private const val ARGUMENT: String = "v"
private const val BOOM: String = "ERR boom"
private const val TWO: Long = 2L

private val WRITING: Script<Long> = Script(SOURCE, Decoders.integer)
private val READING: Script<Long> = Script(SOURCE, Decoders.integer, isReadOnly = true)
private val KEYS: List<Key> = listOf(Key.of(KEY))
private val ARGUMENTS: List<Value> = listOf(Value.of(ARGUMENT))

class ScriptsTest : FunSpec({
    context("a script") {
        test("knows the SHA-1 digest of its source and keeps it") {
            val script = Script(SOURCE, Decoders.integer)

            script.digest() shouldBe DIGEST
            script.digest() shouldBe DIGEST
        }

        test("hides its source and its digest") {
            WRITING.toString() shouldNotContain SOURCE
            WRITING.toString() shouldNotContain DIGEST
            WRITING.toString() shouldBe "Script(8 characters, isReadOnly=false)"
        }

        test("equals a script of the same source, decoder and mode") {
            Script(SOURCE, Decoders.integer) shouldBe WRITING
            Script(SOURCE, Decoders.integer).hashCode() shouldBe WRITING.hashCode()
            READING shouldNotBe WRITING
            Script(OTHER_SOURCE, Decoders.integer) shouldNotBe WRITING
            Script(SOURCE, Decoders.text) shouldNotBe WRITING
            WRITING.equals(SOURCE) shouldBe false
        }
    }

    context("the commands of a script") {
        test("evaluate it from its source or its digest, read-only or not") {
            Scripts.evaluate(WRITING, KEYS, ARGUMENTS).texts shouldBe listOf("EVAL", SOURCE, "1", KEY, ARGUMENT)
            Scripts.evaluate(READING).texts shouldBe listOf("EVAL_RO", SOURCE, "0")
            Scripts.evaluateCached(READING).texts shouldBe listOf("EVALSHA_RO", DIGEST, "0")
            Scripts.evaluateCached(WRITING, KEYS, ARGUMENTS).texts shouldBe
                listOf(EVALSHA, DIGEST, "1", KEY, ARGUMENT)
        }

        test("declare a read-only script safe and every other one unsafe") {
            Scripts.evaluateCached(WRITING).safety shouldBe Safety.Unsafe
            Scripts.evaluate(WRITING).safety shouldBe Safety.Unsafe
            Scripts.evaluate(READING).safety shouldBe Safety.ReadOnly
            Scripts.evaluateCached(READING).safety shouldBe Safety.ReadOnly
        }

        test("carry the keys as keys") {
            Scripts.evaluate(WRITING, KEYS, ARGUMENTS).keys shouldBe KEYS
        }
    }

    context("evaluating").config(coroutineTestScope = true) {
        test("loads the script from its source when the server forgot it") {
            val fake = FakeCommands { command ->
                error("NOSCRIPT No matching script").takeIf { command.name == EVALSHA } ?: integer(1)
            }

            fake.evaluate(WRITING, KEYS, ARGUMENTS) shouldBe succeeded(1L)
            fake.names shouldBe listOf(EVALSHA, "EVAL")
        }

        test("passes on every other outcome") {
            val failing = FakeCommands { error(BOOM) }
            val cached = FakeCommands { integer(TWO) }

            failing.evaluate(WRITING) shouldBe failedWith(BOOM)
            cached.evaluate(READING) shouldBe succeeded(TWO)
            failing.commands.size shouldBe 1
            cached.names shouldBe listOf("EVALSHA_RO")
        }
    }

    context("the script cache").config(coroutineTestScope = true) {
        test("loads, checks, flushes and kills scripts") {
            val fake = FakeCommands { command ->
                val isExists = command.subcommand == "EXISTS"
                elements(integer(1)).takeIf { isExists } ?: OK.takeIf { command.subcommand != "LOAD" } ?: bulk(DIGEST)
            }

            fake.execute(Scripts.load(WRITING)) shouldBe succeeded(DIGEST)
            fake.execute(Scripts.exist(listOf(WRITING))) shouldBe succeeded(listOf(true))
            fake.execute(Scripts.flush()) shouldBe succeeded(Unit)
            fake.execute(Scripts.kill()) shouldBe succeeded(Unit)

            fake.sent shouldBe listOf(
                listOf(SCRIPT, "LOAD", SOURCE),
                listOf(SCRIPT, "EXISTS", DIGEST),
                listOf(SCRIPT, "FLUSH"),
                listOf(SCRIPT, "KILL"),
            )
            Scripts.load(WRITING).safety shouldBe Safety.Idempotent
            Scripts.kill().safety shouldBe Safety.Unsafe
        }
    }
})
