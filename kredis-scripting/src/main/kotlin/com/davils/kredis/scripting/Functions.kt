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
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.scripting.Scripts.invoked
import com.davils.kredis.scripting.internal.FunctionDecoders
import kotlinx.io.bytestring.encodeToByteString

/**
 * The commands of Redis functions: `FCALL`, `FCALL_RO` and the libraries of the server. A function that only reads
 * runs as `FCALL_RO` and is [Safety.ReadOnly]; any other call is [Safety.Unsafe]. Names, sources, keys and arguments
 * travel as arguments of their own and are never joined into text.
 *
 * @since 1.0.0
 */
public object Functions {
    private const val FUNCTION: String = "FUNCTION"
    private const val CALL: String = "FCALL"
    private const val READ_ONLY_CALL: String = "FCALL_RO"

    private val payload: Decoder<Value> = Decoders.mapped(Decoders.bytes, ::Value)

    /**
     * Loads [library] into the server.
     *
     * @param library the library.
     * @param isReplacing whether a library of the same name is replaced; loading it twice then changes nothing, so
     *   the command is [Safety.Idempotent], while without it the second load fails.
     * @return the command, which answers the name of the library.
     * @since 1.0.0
     */
    public fun load(library: FunctionLibrary, isReplacing: Boolean = false): Command<String> = command(
        name = FUNCTION,
        decoder = Decoders.text,
        safety = Safety.Idempotent.takeIf { isReplacing } ?: Safety.Unsafe,
        subcommand = "LOAD",
    ) {
        if (isReplacing) token("REPLACE")
        bytes(library.source.encodeToByteString())
    }

    /**
     * Calls [function].
     *
     * @param R the type of the decoded result.
     * @param function the name of the function.
     * @param decoder the decoder of its result.
     * @param keys the keys the function touches.
     * @param arguments the arguments.
     * @param isReadOnly whether the function only reads, so it runs as `FCALL_RO`; the server refuses a function
     *   without the `no-writes` flag there.
     * @return the command.
     * @since 1.0.0
     */
    public fun <R> call(
        function: String,
        decoder: Decoder<R>,
        keys: List<Key> = emptyList(),
        arguments: List<Value> = emptyList(),
        isReadOnly: Boolean = false,
    ): Command<R> = command(
        name = READ_ONLY_CALL.takeIf { isReadOnly } ?: CALL,
        decoder = decoder,
        safety = Safety.ReadOnly.takeIf { isReadOnly } ?: Safety.Unsafe,
    ) {
        bytes(function.encodeToByteString())
        invoked(keys, arguments)
    }

    /**
     * Deletes the library named [library] with every function of it.
     *
     * @param library the name of the library.
     * @return the command.
     * @since 1.0.0
     */
    public fun delete(library: String): Command<Unit> = command(
        name = FUNCTION,
        decoder = Decoders.ok,
        safety = Safety.Idempotent,
        subcommand = "DELETE",
    ) { bytes(library.encodeToByteString()) }

    /**
     * Deletes every library.
     *
     * @return the command.
     * @since 1.0.0
     */
    public fun flush(): Command<Unit> = command(
        name = FUNCTION,
        decoder = Decoders.ok,
        safety = Safety.Idempotent,
        subcommand = "FLUSH",
    )

    /**
     * Lists the libraries, all of them or those whose name matches [pattern].
     *
     * @param pattern a glob pattern of library names, or `null` for every library; it is sent as one argument, so
     *   escape the special characters of text that comes from input.
     * @return the command.
     * @since 1.0.0
     */
    public fun list(pattern: String? = null): Command<List<FunctionInfo>> = command(
        name = FUNCTION,
        decoder = FunctionDecoders.libraries,
        safety = Safety.ReadOnly,
        subcommand = "LIST",
    ) {
        pattern?.let { present ->
            token("LIBRARYNAME")
            bytes(present.encodeToByteString())
        }
    }

    /**
     * Dumps every library in the binary format of `FUNCTION RESTORE`.
     *
     * @return the command, which answers the dump.
     * @since 1.0.0
     */
    public fun dump(): Command<Value> = command(
        name = FUNCTION,
        decoder = payload,
        safety = Safety.ReadOnly,
        subcommand = "DUMP",
    )

    /**
     * Restores the libraries of [dump].
     *
     * @param dump a dump of `FUNCTION DUMP`.
     * @param policy what happens to the libraries the server has already; [RestorePolicy.Append] by default.
     * @return the command.
     * @since 1.0.0
     */
    public fun restore(dump: Value, policy: RestorePolicy = RestorePolicy.Append): Command<Unit> = command(
        name = FUNCTION,
        decoder = Decoders.ok,
        subcommand = "RESTORE",
    ) {
        value(dump)
        token(policy.token)
    }

    /**
     * Stops the function that runs, if it has not written yet.
     *
     * @return the command.
     * @since 1.0.0
     */
    public fun kill(): Command<Unit> = command(name = FUNCTION, decoder = Decoders.ok, subcommand = "KILL")
}
