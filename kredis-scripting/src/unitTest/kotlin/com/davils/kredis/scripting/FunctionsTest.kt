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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.scripting.fixture.OK
import com.davils.kredis.scripting.fixture.bulk
import com.davils.kredis.scripting.fixture.elements
import com.davils.kredis.scripting.fixture.entries
import com.davils.kredis.scripting.fixture.error
import com.davils.kredis.scripting.fixture.failedWith
import com.davils.kredis.scripting.fixture.integer
import com.davils.kredis.scripting.fixture.names
import com.davils.kredis.scripting.fixture.sent
import com.davils.kredis.scripting.fixture.succeeded
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val NAME: String = "kredis"
private const val LIBRARY_FIELD: String = "library_name"
private const val ENGINE_FIELD: String = "engine"
private const val FUNCTIONS_FIELD: String = "functions"
private const val ENGINE: String = "LUA"
private const val FCALL: String = "FCALL"
private const val FUNCTION: String = "FUNCTION"
private const val LOAD: String = "LOAD"
private const val LIST: String = "LIST"
private const val REPLACE: String = "REPLACE"
private const val GREET: String = "greet"
private const val DUMPED: String = "x"
private const val SOURCE: String = "#!lua name=kredis\nredis.register_function('greet', function() return 1 end)"
private const val MISSING: String = "ERR Function not found"
private const val BOOM: String = "ERR boom"
private val LIBRARY: FunctionLibrary = FunctionLibrary(name = NAME, source = SOURCE)
private val INFO: FunctionInfo = FunctionInfo(library = NAME, engine = ENGINE, functions = listOf(GREET))

private val LISTED = entries(
    LIBRARY_FIELD to bulk(NAME),
    ENGINE_FIELD to bulk(ENGINE),
    FUNCTIONS_FIELD to elements(entries("name" to bulk(GREET), "flags" to elements())),
)

private fun forgettingServer(): FakeCommands {
    var isLoaded = false
    return FakeCommands { command ->
        val isFunction = command.name == FUNCTION
        val reply = OK.takeIf { isFunction } ?: integer(1).takeIf { isLoaded } ?: error(MISSING)
        if (isFunction) isLoaded = true
        reply
    }
}

class FunctionsTest : FunSpec({
    context("libraries").config(coroutineTestScope = true) {
        test("are loaded, listed, deleted, flushed, dumped, restored and killed") {
            val fake = FakeCommands { command ->
                val replies = mapOf(LOAD to bulk(NAME), LIST to elements(LISTED), "DUMP" to bulk(DUMPED))
                replies[command.subcommand] ?: OK
            }

            fake.execute(Functions.load(LIBRARY)) shouldBe succeeded(NAME)
            fake.execute(Functions.load(LIBRARY, isReplacing = true)) shouldBe succeeded(NAME)
            fake.execute(Functions.list(NAME)) shouldBe succeeded(listOf(INFO))
            fake.execute(Functions.list())
            fake.execute(Functions.delete(NAME)) shouldBe succeeded(Unit)
            fake.execute(Functions.flush()) shouldBe succeeded(Unit)
            fake.execute(Functions.dump()) shouldBe succeeded(Value.of(DUMPED))
            fake.execute(Functions.restore(Value.of(DUMPED), RestorePolicy.Replace)) shouldBe succeeded(Unit)
            fake.execute(Functions.restore(Value.of(DUMPED)))
            fake.execute(Functions.kill()) shouldBe succeeded(Unit)

            fake.sent shouldBe listOf(
                listOf(FUNCTION, LOAD, SOURCE),
                listOf(FUNCTION, LOAD, REPLACE, SOURCE),
                listOf(FUNCTION, LIST, "LIBRARYNAME", NAME),
                listOf(FUNCTION, LIST),
                listOf(FUNCTION, "DELETE", NAME),
                listOf(FUNCTION, "FLUSH"),
                listOf(FUNCTION, "DUMP"),
                listOf(FUNCTION, "RESTORE", DUMPED, REPLACE),
                listOf(FUNCTION, "RESTORE", DUMPED, "APPEND"),
                listOf(FUNCTION, "KILL"),
            )
        }

        test("are loaded idempotently only when they replace") {
            Functions.load(LIBRARY).safety shouldBe Safety.Unsafe
            Functions.load(LIBRARY, isReplacing = true).safety shouldBe Safety.Idempotent
            Functions.list().safety shouldBe Safety.ReadOnly
            Functions.restore(Value.of(DUMPED), RestorePolicy.Flush).safety shouldBe Safety.Unsafe
            RestorePolicy.Flush.token shouldBe "FLUSH"
        }

        test("refuse listings of the wrong shape") {
            val replies = listOf(
                elements(integer(1)),
                elements(entries(LIBRARY_FIELD to bulk(NAME))),
                elements(
                    entries(LIBRARY_FIELD to integer(1), ENGINE_FIELD to bulk(ENGINE), FUNCTIONS_FIELD to elements()),
                ),
                elements(
                    entries(LIBRARY_FIELD to bulk(NAME), ENGINE_FIELD to integer(1), FUNCTIONS_FIELD to elements()),
                ),
                elements(
                    entries(
                        LIBRARY_FIELD to bulk(NAME),
                        ENGINE_FIELD to bulk(ENGINE),
                        FUNCTIONS_FIELD to elements(entries()),
                    ),
                ),
                elements(
                    entries(
                        LIBRARY_FIELD to bulk(NAME),
                        ENGINE_FIELD to bulk(ENGINE),
                        FUNCTIONS_FIELD to elements(integer(1)),
                    ),
                ),
            )

            replies.forEach { reply ->
                val listed = FakeCommands { reply }.execute(Functions.list())
                listed.shouldBeInstanceOf<Outcome.Failure<*>>()
            }
        }
    }

    context("a library and its listing") {
        test("hide the name and the source of the library") {
            LIBRARY.toString() shouldNotContain NAME
            LIBRARY.toString() shouldNotContain GREET
            INFO.toString() shouldBe "FunctionInfo(engine=LUA, 1 functions)"
        }

        test("escape an engine whose name forges a line or controls a terminal") {
            val forged = FunctionInfo(library = NAME, engine = "LUA\nforged\u001b[2J", functions = listOf(GREET))
            val shown = forged.toString()
            shown shouldNotContain "\n"
            shown shouldNotContain "\u001b"
            shown shouldBe "FunctionInfo(engine=LUA\\nforged\\u{001B}[2J, 1 functions)"
        }

        test("equal values of the same content") {
            FunctionLibrary(name = NAME, source = SOURCE) shouldBe LIBRARY
            FunctionLibrary(name = NAME, source = SOURCE).hashCode() shouldBe LIBRARY.hashCode()
            FunctionLibrary(name = GREET, source = SOURCE) shouldNotBe LIBRARY
            FunctionLibrary(name = NAME, source = GREET) shouldNotBe LIBRARY
            LIBRARY.equals(NAME) shouldBe false
            val same = FunctionInfo(library = NAME, engine = ENGINE, functions = listOf(GREET))
            same shouldBe INFO
            same.hashCode() shouldBe INFO.hashCode()
            FunctionInfo(library = GREET, engine = ENGINE, functions = listOf(GREET)) shouldNotBe INFO
            FunctionInfo(library = NAME, engine = NAME, functions = listOf(GREET)) shouldNotBe INFO
            FunctionInfo(library = NAME, engine = ENGINE, functions = emptyList()) shouldNotBe INFO
            INFO.equals(NAME) shouldBe false
        }
    }

    context("calling").config(coroutineTestScope = true) {
        test("calls functions with keys and arguments, read-only or not") {
            val fake = FakeCommands { integer(1) }
            val keys = listOf(Key.of("k"))
            val arguments = listOf(Value.of("v"))

            fake.call(
                library = LIBRARY,
                function = GREET,
                decoder = Decoders.integer,
                keys = keys,
                arguments = arguments,
            ) shouldBe succeeded(1L)
            fake.call(library = LIBRARY, function = GREET, decoder = Decoders.integer, isReadOnly = true)

            fake.sent shouldBe listOf(listOf(FCALL, GREET, "1", "k", "v"), listOf("FCALL_RO", GREET, "0"))
            Functions.call(GREET, Decoders.integer).safety shouldBe Safety.Unsafe
            Functions.call(GREET, Decoders.integer, isReadOnly = true).safety shouldBe Safety.ReadOnly
        }

        test("loads the library again when the server lost it") {
            val fake = forgettingServer()

            fake.call(LIBRARY, GREET, Decoders.integer) shouldBe succeeded(1L)
            fake.names shouldBe listOf(FCALL, FUNCTION, FCALL)
            fake.sent[1] shouldBe listOf(FUNCTION, LOAD, REPLACE, SOURCE)
        }

        test("passes on a failed load and every other failure") {
            val refusing = FakeCommands { error(MISSING) }
            val broken = FakeCommands { error(BOOM) }
            val failing = FakeCommands { command -> integer(1).takeIf { command.name == FUNCTION } ?: error(BOOM) }

            refusing.call(LIBRARY, GREET, Decoders.integer) shouldBe failedWith(MISSING)
            broken.call(LIBRARY, GREET, Decoders.integer) shouldBe failedWith(BOOM)
            failing.call(LIBRARY, GREET, Decoders.integer) shouldBe failedWith(BOOM)
            refusing.commands.size shouldBe 2
            broken.commands.size shouldBe 1
        }

        test("passes on a failure that is no error of the server") {
            val fake = FakeCommands { bulk(GREET) }

            fake.call(LIBRARY, GREET, Decoders.integer).shouldBeInstanceOf<Outcome.Failure<*>>()
            fake.commands.size shouldBe 1
        }
    }
})
