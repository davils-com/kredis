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

package com.davils.kredis.cluster.execution

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.cluster.Slots
import com.davils.kredis.cluster.internal.Pinning
import com.davils.kredis.cluster.internal.TransactionScope
import com.davils.kredis.cluster.internal.settleFailed
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason

/**
 * An optimistic transaction of a cluster, pinned to the node that serves one hash slot: it runs on a connection of
 * the pool of that node as a transaction of `kredis-core` does, and every command, watched key and committed command
 * must lie in [slot] or have no key at all. A command that touches another slot is refused with
 * [UnsupportedReason.CrossSlot] before anything is sent; a commit with such a command sends nothing and
 * settles every command with that failure. A transaction commits at most once and is never tried again.
 *
 * @property slot the slot every key of the transaction must lie in.
 * @param scope the transaction of the node.
 * @param observer is told about every failure, so the cluster can refresh its topology after a redirect.
 * @since 1.0.0
 */
public class SlotTransaction internal constructor(
    public val slot: Int,
    private val scope: TransactionScope,
    private val observer: (ClientFailure) -> Unit,
) : Commands {
    /**
     * Runs [command] on the connection of the transaction, before it commits.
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
     * Watches [keys], so the transaction aborts when one of them changes before it commits.
     *
     * @param keys the keys; at least one, every one in [slot] as [Slots] computes it.
     * @return whether the server watches them.
     * @since 1.0.0
     */
    public suspend fun watch(keys: Collection<Key>): Outcome<Unit, ClientFailure> {
        val refusal = Pinning.refusalOf(keys, slot)
        if (refusal != null) return Outcome.Failure(refusal)
        return scope.watch(keys).onFailure(observer)
    }

    /**
     * Commits the commands [block] queues, in one write of `MULTI`, the commands and `EXEC`.
     *
     * @param T the type of the value of the block.
     * @param block queues the commands; their keys must lie in [slot].
     * @return how `EXEC` ended the transaction; every queued command settles its own result.
     * @since 1.0.0
     */
    public suspend fun <T> commit(block: Pipeline.() -> T): TransactionResult<T> {
        val pipeline = Pipeline()
        val value = pipeline.block()
        val entries = pipeline.queued
        val refusal = Pinning.refusalOf(entries.flatMap { entry -> entry.command.keys }, slot)
        if (refusal != null) return refused(entries, refusal)
        return when (val result = scope.commit(entries)) {
            is TransactionResult.Committed -> TransactionResult.Committed(value)
            TransactionResult.Aborted -> TransactionResult.Aborted
            is TransactionResult.Failed -> result.also { failed -> observer(failed.failure) }
        }
    }

    override fun toString(): String = "SlotTransaction(slot=$slot)"

    private fun refused(entries: List<Queued<*>>, refusal: ClientFailure): TransactionResult<Nothing> {
        entries.forEach { entry -> entry.settleFailed(refusal) }
        return TransactionResult.Failed(refusal)
    }
}
