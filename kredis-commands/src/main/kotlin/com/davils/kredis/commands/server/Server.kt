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
import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Instant

/**
 * The commands of the server: `PING`, `ECHO`, `DBSIZE`, `INFO`, `TIME`, `FLUSHDB`, `CONFIG` and `MEMORY USAGE`.
 * Every function only builds a command; run it through any `Commands`. The text of `INFO` and the values of `CONFIG`
 * come from the server and may describe its whole setup; never show them to someone who may not see it.
 *
 * @since 1.0.0
 */
public object Server {
    private const val CONFIG: String = "CONFIG"
    private const val ASYNC: String = "ASYNC"
    private const val SYNC: String = "SYNC"

    /**
     * `PING`: whether the server answers.
     *
     * @return the command, which decodes the status, `PONG`.
     * @since 1.0.0
     */
    public fun ping(): Command<String> = command("PING", Decoders.status, Safety.ReadOnly)

    /**
     * `ECHO`: answers [value].
     *
     * @param value the value.
     * @return the command, which decodes the value.
     * @since 1.0.0
     */
    public fun echo(value: Value): Command<Value> =
        command("ECHO", ValueDecoders.value, Safety.ReadOnly) { value(value) }

    /**
     * `DBSIZE`: how many keys the database of the connection holds.
     *
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun databaseSize(): Command<Long> = command("DBSIZE", Decoders.integer, Safety.ReadOnly)

    /**
     * `INFO`: the information of the server, as text.
     *
     * @param section the section, such as `memory`, or `null` for the default sections.
     * @return the command, which decodes the text, from bulk and verbatim strings alike.
     * @since 1.0.0
     */
    public fun info(section: String? = null): Command<String> =
        command("INFO", Decoders.text, Safety.ReadOnly) { section?.let { present -> token(present) } }

    /**
     * `TIME`: the clock of the server.
     *
     * @return the command, which decodes the time in microseconds.
     * @since 1.0.0
     */
    public fun time(): Command<Instant> = command("TIME", ServerDecoders.time, Safety.ReadOnly)

    /**
     * `LASTSAVE`: when the server last saved its data to disk.
     *
     * @return the command, which decodes the time in seconds.
     * @since 1.0.0
     */
    public fun lastSave(): Command<Instant> = command("LASTSAVE", ServerDecoders.seconds, Safety.ReadOnly)

    /**
     * `FLUSHDB`: deletes every key of the database of the connection. It cannot be undone.
     *
     * @param isAsynchronous whether the memory is freed in the background.
     * @return the command.
     * @since 1.0.0
     */
    public fun flushDatabase(isAsynchronous: Boolean = false): Command<Unit> =
        command("FLUSHDB", Decoders.ok, Safety.Idempotent) { token(ASYNC.takeIf { isAsynchronous } ?: SYNC) }

    /**
     * `CONFIG GET`: the parameters of the configuration that match [pattern].
     *
     * @param pattern the pattern of the names.
     * @return the command, which decodes the names and their values.
     * @since 1.0.0
     */
    public fun configGet(pattern: Pattern): Command<Map<String, String>> = command(
        name = CONFIG,
        decoder = ServerDecoders.textMap,
        safety = Safety.ReadOnly,
        subcommand = "GET",
    ) { bytes(pattern.bytes) }

    /**
     * `CONFIG SET`: sets the parameters of [entries], all or none.
     *
     * @param entries the names and their values; Redis refuses an empty map.
     * @return the command.
     * @since 1.0.0
     */
    public fun configSet(entries: Map<String, String>): Command<Unit> = command(
        name = CONFIG,
        decoder = Decoders.ok,
        safety = Safety.Idempotent,
        subcommand = "SET",
    ) {
        entries.forEach { (name, value) ->
            token(name)
            token(value)
        }
    }

    /**
     * `MEMORY USAGE`: how many bytes the key and its value take.
     *
     * @param key the key.
     * @return the command, which decodes the bytes or `null` for a missing key.
     * @since 1.0.0
     */
    public fun memoryUsage(key: Key): Command<Long?> = command(
        name = "MEMORY",
        decoder = ValueDecoders.nullableInteger,
        safety = Safety.ReadOnly,
        subcommand = "USAGE",
    ) { key(key) }
}
