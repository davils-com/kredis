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
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode

/**
 * Runs [script] by its digest and, when the server answers `NOSCRIPT` because it lost the script, once more from its
 * source, which also caches it again. Every other outcome is passed on as it is.
 *
 * @receiver what runs the commands, such as a client or a transaction.
 * @param R the type of the decoded result.
 * @param script the script.
 * @param keys the keys the script touches.
 * @param arguments the arguments.
 * @return the decoded result, or why the script failed.
 * @since 1.0.0
 */
public suspend fun <R> Commands.evaluate(
    script: Script<R>,
    keys: List<Key> = emptyList(),
    arguments: List<Value> = emptyList(),
): Outcome<R, ClientFailure> {
    val cached = execute(Scripts.evaluateCached(script, keys, arguments))
    if (!isMissingScript(cached)) return cached
    return execute(Scripts.evaluate(script, keys, arguments))
}

private fun isMissingScript(result: Outcome<*, ClientFailure>): Boolean {
    val failure = (result as? Outcome.Failure)?.failure as? ClientFailure.Server
    return failure?.code == ErrorCode.NoScript
}
