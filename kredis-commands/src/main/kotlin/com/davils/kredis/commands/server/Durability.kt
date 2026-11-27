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

import com.davils.kredis.commands.internal.Timeouts
import com.davils.kredis.commands.internal.milliseconds
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration

/**
 * The commands that wait until the writes of a connection are durable: `WAIT` and `WAITAOF`. Both count only the
 * writes sent on their own connection, so they block and run only through `BlockingCommands`, inside the exclusive
 * scope that sent the writes; a shared connection refuses them. Neither makes a write durable that was not, and
 * neither is retried once it left the process.
 *
 * Both wait at most their timeout: [Duration.INFINITE] and zero wait without limit, as Redis reads zero, a positive
 * timeout below one millisecond waits one millisecond and a negative timeout is refused by the server.
 *
 * @since 1.0.0
 */
public object Durability {
    private const val LOCAL: Long = 1
    private const val NONE: Long = 0

    /**
     * `WAIT`: waits until [replicas] replicas acknowledged the writes of the connection.
     *
     * @param replicas how many replicas to wait for, zero or more.
     * @param timeout how long the server waits at most.
     * @return the command, which decodes how many replicas acknowledged, fewer than [replicas] when the timeout ran
     *   out.
     * @since 1.0.0
     */
    public fun waitForReplicas(replicas: Int, timeout: Duration): BlockingCommand<Long> {
        val wait = command("WAIT", Decoders.integer) {
            number(replicas.toLong())
            milliseconds(timeout)
        }
        return Timeouts.blocking(wait, timeout)
    }

    /**
     * `WAITAOF`: waits until the server itself, if [isLocal], and [replicas] replicas wrote the writes of the
     * connection to their append-only file. Redis refuses [isLocal] when the server keeps no append-only file.
     *
     * @param isLocal whether the server of the connection must have written them too.
     * @param replicas how many replicas to wait for, zero or more.
     * @param timeout how long the server waits at most.
     * @return the command, which decodes how many servers wrote them, fewer than asked for when the timeout ran out.
     * @since 1.0.0
     */
    public fun waitForAppendOnly(
        isLocal: Boolean,
        replicas: Int,
        timeout: Duration,
    ): BlockingCommand<AppendOnlyAcknowledgement> {
        val wait = command("WAITAOF", ServerDecoders.acknowledgement) {
            number(LOCAL.takeIf { isLocal } ?: NONE)
            number(replicas.toLong())
            milliseconds(timeout)
        }
        return Timeouts.blocking(wait, timeout)
    }
}
