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
import com.davils.kredis.core.execution.Exclusive
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

internal object Refusals {
    private const val BLOCK: String = "BLOCK"

    private val blocking: Set<String> = setOf(
        "BLPOP", "BRPOP", "BLMOVE", "BRPOPLPUSH", "BLMPOP", "BZPOPMIN", "BZPOPMAX", "BZMPOP", "WAIT", "WAITAOF",
    )

    private val conditionallyBlocking: Set<String> = setOf("XREAD", "XREADGROUP")

    fun ofShared(command: Command<*>): ClientFailure? = reasonOf(command)?.let(ClientFailure::Unsupported)

    fun ofBatch(commands: List<Command<*>>): ClientFailure? {
        if (commands.size > Limits.MAX_PIPELINE_COMMANDS) return ClientFailure.Unsupported(UnsupportedReason.TooLarge)
        return commands.firstNotNullOfOrNull(::ofShared)
    }

    private fun reasonOf(command: Command<*>): UnsupportedReason? {
        val name = command.name.uppercase()
        return UnsupportedReason.StatefulCommand.takeIf { name in Exclusive.STATEFUL }
            ?: UnsupportedReason.BlockingCommand.takeIf { isBlocking(command, name) }
            ?: UnsupportedReason.TooLarge.takeIf { command.arguments.size > Limits.MAX_ARGUMENTS }
    }

    private fun isBlockToken(bytes: ByteString): Boolean = bytes.decodeToString().uppercase() == BLOCK

    private fun isBlocking(command: Command<*>, name: String): Boolean {
        val isConditional = name in conditionallyBlocking
        val hasBlock = isConditional && command.arguments.any { argument -> isBlockToken(argument.bytes) }
        return name in blocking || hasBlock
    }
}
