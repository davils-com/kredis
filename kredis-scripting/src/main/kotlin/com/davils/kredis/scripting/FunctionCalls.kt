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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.scripting

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Decoder

private const val MISSING: String = "Function not found"

/**
 * Calls [function] of [library] and, when the server answers that the function is not found because it lost the
 * library, loads [library] with `FUNCTION LOAD REPLACE` and calls once more. A failed load and every other outcome
 * are passed on as they are.
 *
 * @receiver what runs the commands, such as a client or a transaction.
 * @param R the type of the decoded result.
 * @param library the library the function belongs to.
 * @param function the name of the function.
 * @param decoder the decoder of its result.
 * @param keys the keys the function touches.
 * @param arguments the arguments.
 * @param isReadOnly whether the function only reads, so it runs as `FCALL_RO`.
 * @return the decoded result, or why the call failed.
 * @since 1.0.0
 */
public suspend fun <R> Commands.call(
    library: FunctionLibrary,
    function: String,
    decoder: Decoder<R>,
    keys: List<Key> = emptyList(),
    arguments: List<Value> = emptyList(),
    isReadOnly: Boolean = false,
): Outcome<R, ClientFailure> {
    val command = Functions.call(
        function = function,
        decoder = decoder,
        keys = keys,
        arguments = arguments,
        isReadOnly = isReadOnly,
    )
    val called = execute(command)
    if (!isMissingFunction(called)) return called
    val loaded = execute(Functions.load(library, isReplacing = true))
    return loaded.flatMap { execute(command) }
}

private fun isMissingFunction(result: Outcome<*, ClientFailure>): Boolean {
    val failure = (result as? Outcome.Failure)?.failure as? ClientFailure.Server ?: return false
    return failure.code == ErrorCode.Generic && failure.hasMessage(MISSING)
}
