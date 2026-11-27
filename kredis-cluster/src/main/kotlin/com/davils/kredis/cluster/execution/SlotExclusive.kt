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

package com.davils.kredis.cluster.execution

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.cluster.internal.Pinning
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason

/**
 * A connection of the pool of the node that serves one hash slot, lent to one block, for blocking commands and for
 * commands that must follow one another on one connection, as an exclusive scope of `kredis-core` lends it. Every
 * command must lie in [slot] or have no key at all; a command that touches another slot is refused with
 * [UnsupportedReason.CrossSlot] before anything is sent. The scope ends with its block.
 *
 * @property slot the slot every key of the scope must lie in.
 * @param scope the exclusive scope of the node.
 * @param observer is told about every failure, so the cluster can refresh its topology after a redirect.
 * @since 1.0.0
 */
public class SlotExclusive internal constructor(
    public val slot: Int,
    private val scope: BlockingCommands,
    private val observer: (ClientFailure) -> Unit,
) : BlockingCommands {
    /**
     * Runs [command] on the connection of the scope.
     *
     * @param R the type of the decoded reply.
     * @param command the command; its keys must lie in [slot].
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        val refusal = Pinning.refusalOf(command.keys, slot)
        if (refusal != null) return Outcome.Failure(refusal)
        return scope.execute(command).onFailure(observer)
    }

    /**
     * Runs the blocking [command] on the connection of the scope, waiting for its timeout on top of the command
     * timeout of the node.
     *
     * @param R the type of the decoded reply.
     * @param command the command; its keys must lie in [slot].
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val refusal = Pinning.refusalOf(command.command.keys, slot)
        if (refusal != null) return Outcome.Failure(refusal)
        return scope.block(command).onFailure(observer)
    }

    override fun toString(): String = "SlotExclusive(slot=$slot)"
}
