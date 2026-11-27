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

package com.davils.kredis.patterns.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.fixture.fake.RecordedCommand
import com.davils.kredis.scripting.Script
import kotlinx.coroutines.delay
import kotlin.time.Duration

class Scripted {
    private val scripts = mutableMapOf<String, (RecordedCommand) -> Reply>()

    private val plain = mutableMapOf<String, (RecordedCommand) -> Reply>()

    private val fake: FakeCommands = FakeCommands(::respond)

    var outage: ClientFailure? = null

    var calls: Int = 0
        private set

    val commands: BlockingCommands = object : BlockingCommands {
        override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
            calls++
            return outage?.let { failure -> Outcome.Failure(failure) } ?: fake.execute(command)
        }

        override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> {
            calls++
            delay(command.timeout ?: Duration.ZERO)
            return outage?.let { failure -> Outcome.Failure(failure) } ?: fake.block(command)
        }
    }

    val recorded: List<RecordedCommand> get() = fake.commands

    suspend fun on(script: Script<*>, reply: (RecordedCommand) -> Reply) {
        scripts[script.digest()] = reply
    }

    fun on(name: String, reply: (RecordedCommand) -> Reply) {
        plain[name] = reply
    }

    suspend fun calls(script: Script<*>): List<RecordedCommand> {
        val digest = script.digest()
        return recorded.filter { command -> command.name == EVALSHA && command.arguments.firstOrNull() == digest }
    }

    fun named(name: String): List<RecordedCommand> = recorded.filter { command -> command.name == name }

    fun words(name: String): List<String> = named(name).first().words

    suspend fun argv(script: Script<*>): List<String> = calls(script).first().argv

    private fun respond(command: RecordedCommand): Reply {
        val script = scripts[command.arguments.firstOrNull()].takeIf { command.name == EVALSHA }
        val handler = script ?: plain[command.name] ?: return UNKNOWN
        return handler(command)
    }

    companion object {
        const val EVALSHA: String = "EVALSHA"

        val UNKNOWN: Reply = Reply.Error("ERR unknown command")
    }
}
