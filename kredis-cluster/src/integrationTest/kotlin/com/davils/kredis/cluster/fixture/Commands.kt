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

package com.davils.kredis.cluster.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlin.time.Duration

internal fun get(key: String): Command<String?> =
    command("GET", Decoders.nullable(Decoders.text), Safety.ReadOnly) { key(Key.of(key)) }

internal fun set(key: String, value: String): Command<Unit> = command("SET", Decoders.ok, Safety.Idempotent) {
    key(Key.of(key))
    value(Value.of(value))
}

internal fun del(key: String): Command<Long> = command("DEL", Decoders.integer, Safety.Idempotent) { key(Key.of(key)) }

internal fun keys(vararg names: String): Command<List<String?>> =
    command("MGET", Decoders.list(Decoders.nullable(Decoders.text)), Safety.ReadOnly) { keys(names.map(Key::of)) }

internal fun popped(key: String, timeout: Duration): BlockingCommand<List<String>?> = BlockingCommand(
    command = command("BLPOP", Decoders.nullable(Decoders.list(Decoders.text)), Safety.Unsafe) {
        key(Key.of(key))
        number(timeout.inWholeSeconds)
    },
    timeout = timeout,
)

internal fun broken(key: String): Command<Unit> = command("SET", Decoders.ok, Safety.Idempotent) { key(Key.of(key)) }

internal val ping: Command<String> = command("PING", Decoders.status, Safety.ReadOnly)

internal fun scanned(cursor: String, prefix: String): Command<List<Reply>> =
    command("SCAN", Decoders.list(Decoders.reply), Safety.ReadOnly) {
        token(cursor)
        token("MATCH")
        token("$prefix*")
    }

internal suspend fun walked(commands: BlockingCommands, prefix: String): List<String> {
    val found = mutableListOf<String>()
    var cursor = START
    do {
        val page = commands.execute(scanned(cursor, prefix))
        val parts = page.getOrNull().orEmpty()
        cursor = parts.firstOrNull()?.let(::textOf) ?: START
        val names = parts.getOrNull(1)?.let(::textsOf)
        found += names.orEmpty()
    } while (cursor != START)
    return found
}

private const val START: String = "0"

private val texts: Decoder<List<String>> = Decoders.list(Decoders.text)

private fun textOf(reply: Reply): String? = (Decoders.text.decode(reply) as? DecodeResult.Decoded)?.value

private fun textsOf(reply: Reply): List<String>? = (texts.decode(reply) as? DecodeResult.Decoded)?.value
