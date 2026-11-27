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

package com.davils.kredis.core.internal.execution

import com.davils.kredis.core.Limits
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import kotlinx.io.bytestring.decodeToString

internal object Refusals {
    private const val BLOCK: String = "BLOCK"
    private const val STREAMS: String = "STREAMS"

    private val blocking: Set<String> = setOf(
        "BLPOP", "BRPOP", "BLMOVE", "BRPOPLPUSH", "BLMPOP", "BZPOPMIN", "BZPOPMAX", "BZMPOP", "WAIT", "WAITAOF",
    )

    private val conditionallyBlocking: Set<String> = setOf("XREAD", "XREADGROUP")

    fun ofShared(command: Command<*>): ClientFailure? = reasonOf(command)?.let(ClientFailure::Unsupported)

    fun isRefusedInSetup(command: Command<*>): Boolean {
        val isBlocking = isBlocking(command, command.name.uppercase())
        return isBlocking || Statefulness.isUntracked(command) || command.arguments.size > Limits.MAX_ARGUMENTS
    }

    fun ofBatch(commands: List<Command<*>>): ClientFailure? {
        if (commands.size > Limits.MAX_PIPELINE_COMMANDS) return ClientFailure.Unsupported(UnsupportedReason.TooLarge)
        return commands.firstNotNullOfOrNull(::ofShared)
    }

    private fun reasonOf(command: Command<*>): UnsupportedReason? {
        val name = command.name.uppercase()
        return UnsupportedReason.StatefulCommand.takeIf { Statefulness.isStateful(command) }
            ?: UnsupportedReason.BlockingCommand.takeIf { isBlocking(command, name) }
            ?: UnsupportedReason.TooLarge.takeIf { command.arguments.size > Limits.MAX_ARGUMENTS }
    }

    private fun isBlocking(command: Command<*>, name: String): Boolean {
        if (name in blocking) return true
        val options = command.arguments.map { argument -> argument.bytes.decodeToString().uppercase() }
        val beforeStreams = options.takeWhile { option -> option != STREAMS }
        return name in conditionallyBlocking && BLOCK in beforeStreams
    }
}
