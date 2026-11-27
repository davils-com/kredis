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

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import kotlinx.io.bytestring.encodeToByteString

/**
 * The commands of Lua scripts: `EVAL`, `EVALSHA`, their read-only forms and the script cache of the server. A script
 * that only reads runs as `EVAL_RO` or `EVALSHA_RO` and is [Safety.ReadOnly]; any other script is [Safety.Unsafe] and
 * is never tried again once it may have reached the server. The source, the keys and the arguments travel as
 * arguments of their own and are never joined into text.
 *
 * @since 1.0.0
 */
public object Scripts {
    private const val SCRIPT: String = "SCRIPT"
    private const val READ_ONLY_SUFFIX: String = "_RO"

    /**
     * Runs [script] from its source.
     *
     * @param R the type of the decoded result.
     * @param script the script.
     * @param keys the keys the script touches, which it reads as `KEYS`.
     * @param arguments the arguments, which it reads as `ARGV`.
     * @return the command.
     * @since 1.0.0
     */
    public fun <R> evaluate(
        script: Script<R>,
        keys: List<Key> = emptyList(),
        arguments: List<Value> = emptyList(),
    ): Command<R> = command(nameOf("EVAL", script), script.decoder, safetyOf(script)) {
        bytes(script.source.encodeToByteString())
        invoked(keys, arguments)
    }

    /**
     * Runs [script] by its digest; the server answers `NOSCRIPT` when it does not cache the script.
     *
     * @param R the type of the decoded result.
     * @param script the script.
     * @param keys the keys the script touches.
     * @param arguments the arguments.
     * @return the command.
     * @since 1.0.0
     */
    public suspend fun <R> evaluateCached(
        script: Script<R>,
        keys: List<Key> = emptyList(),
        arguments: List<Value> = emptyList(),
    ): Command<R> {
        val digest = script.digest()
        return command(nameOf("EVALSHA", script), script.decoder, safetyOf(script)) {
            token(digest)
            invoked(keys, arguments)
        }
    }

    /**
     * Puts [script] into the script cache of the server.
     *
     * @param script the script.
     * @return the command, which answers the digest.
     * @since 1.0.0
     */
    public fun load(script: Script<*>): Command<String> = command(
        name = SCRIPT,
        decoder = Decoders.text,
        safety = Safety.Idempotent,
        subcommand = "LOAD",
    ) { bytes(script.source.encodeToByteString()) }

    /**
     * Asks whether the server caches [scripts].
     *
     * @param scripts the scripts, at least one.
     * @return the command, which answers one flag per script, in order.
     * @since 1.0.0
     */
    public suspend fun exist(scripts: List<Script<*>>): Command<List<Boolean>> {
        val digests = scripts.map { script -> script.digest() }
        return command(
            name = SCRIPT,
            decoder = Decoders.list(Decoders.boolean),
            safety = Safety.ReadOnly,
            subcommand = "EXISTS",
        ) { digests.forEach(::token) }
    }

    /**
     * Empties the script cache of the server.
     *
     * @return the command.
     * @since 1.0.0
     */
    public fun flush(): Command<Unit> = command(
        name = SCRIPT,
        decoder = Decoders.ok,
        safety = Safety.Idempotent,
        subcommand = "FLUSH",
    )

    /**
     * Stops the script that runs, if it has not written yet.
     *
     * @return the command.
     * @since 1.0.0
     */
    public fun kill(): Command<Unit> = command(name = SCRIPT, decoder = Decoders.ok, subcommand = "KILL")

    internal fun CommandBuilder.invoked(keys: List<Key>, arguments: List<Value>) {
        number(keys.size.toLong())
        keys(keys)
        values(arguments)
    }

    private fun nameOf(name: String, script: Script<*>): String =
        "$name$READ_ONLY_SUFFIX".takeIf { script.isReadOnly } ?: name

    private fun safetyOf(script: Script<*>): Safety = Safety.ReadOnly.takeIf { script.isReadOnly } ?: Safety.Unsafe
}
