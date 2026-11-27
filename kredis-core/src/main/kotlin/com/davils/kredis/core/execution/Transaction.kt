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

package com.davils.kredis.core.execution

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.internal.execution.Replies
import com.davils.kredis.core.internal.execution.Statefulness
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * An optimistic transaction on a connection of the pool: commands before [commit] read the state, [watch] makes the
 * transaction abort when a key changes before `EXEC`, and [commit] sends `MULTI`, the queued commands and `EXEC` in
 * one write. A transaction commits at most once; it is never tried again by the client, because its effect cannot be
 * known after a failure whose result is unknown.
 *
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class Transaction internal constructor(private val scoped: Scoped) : Commands {
    private val watching = AtomicBoolean(false)

    private val finished = AtomicBoolean(false)

    private val released = AtomicBoolean(false)

    internal val isReusable: Boolean get() = released.load() && scoped.connection.outstanding == 0

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        val refusal = refusalOf(command)
        return refusal?.let { found -> Outcome.Failure(found) } ?: scoped.run(command)
    }

    private fun refusalOf(command: Command<*>): ClientFailure? {
        if (finished.load()) return ClientFailure.Unsupported(UnsupportedReason.ScopeEnded)
        val isStateful = Statefulness.isStateful(command)
        return ClientFailure.Unsupported(UnsupportedReason.StatefulCommand).takeIf { isStateful }
    }

    /**
     * Watches [keys], so the transaction aborts when one of them changes before it commits.
     *
     * @param keys the keys; at least one.
     * @return whether the server watches them.
     * @since 1.0.0
     */
    public suspend fun watch(keys: Collection<Key>): Outcome<Unit, ClientFailure> {
        if (finished.load()) return ended()
        watching.store(true)
        return scoped.run(command("WATCH", Decoders.ok, Safety.Idempotent) { keys(keys) })
    }

    /**
     * Commits the commands [block] queues.
     *
     * @param T the type of the value of the block.
     * @param block queues the commands.
     * @return how `EXEC` ended the transaction; every queued command settles its own result.
     * @since 1.0.0
     */
    public suspend fun <T> commit(block: Pipeline.() -> T): TransactionResult<T> {
        if (!finished.compareAndSet(expectedValue = false, newValue = true)) {
            return TransactionResult.Failed(ClientFailure.Unsupported(UnsupportedReason.ScopeEnded))
        }
        val pipeline = Pipeline()
        val value = pipeline.block()
        val queued = pipeline.queued
        val replies = scoped.exchanged(framesOf(queued))
        watching.store(false)
        return when (val executed = replies.last()) {
            is Outcome.Success -> settled(queued, executed.value, value)
            is Outcome.Failure -> failed(queued, executed.failure)
        }
    }

    internal suspend fun finish() {
        finished.store(true)
        released.store(!watching.load() || isUnwatched())
    }

    private suspend fun isUnwatched(): Boolean {
        val reply = scoped.exchanged(listOf(Frame.of(UNWATCH))).single()
        watching.store(false)
        return (reply as? Outcome.Success)?.value !is Reply.Error && reply is Outcome.Success
    }

    private fun framesOf(queued: List<Queued<*>>): List<Frame> =
        listOf(Frame.of(MULTI)) + queued.map { entry -> Frame.of(entry.command) } + listOf(Frame.of(EXEC))

    private fun <T> settled(queued: List<Queued<*>>, reply: Reply, value: T): TransactionResult<T> {
        if (reply == Reply.Nil) return aborted(queued)
        return when (val executed = executedOf(reply, queued.size)) {
            is Outcome.Success -> committed(queued, executed.value, value)
            is Outcome.Failure -> failed(queued, executed.failure)
        }
    }

    private fun executedOf(reply: Reply, expected: Int): Outcome<List<Reply>, ClientFailure> {
        if (reply is Reply.Error) return Outcome.Failure(Replies.serverFailure(reply, scoped.diagnostics))
        val elements = Decoders.itemsOf(reply)?.takeIf { items -> items.size == expected }
        return elements?.let { items -> Outcome.Success(items) } ?: Outcome.Failure(ClientFailure.Decode(EXEC))
    }

    private fun <T> committed(queued: List<Queued<*>>, elements: List<Reply>, value: T): TransactionResult<T> {
        queued.zip(elements).forEach { (entry, element) -> entry.settled(element) }
        return TransactionResult.Committed(value)
    }

    private fun aborted(queued: List<Queued<*>>): TransactionResult<Nothing> {
        queued.forEach { entry ->
            entry.settle(
                Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NotExecuted)),
            )
        }
        return TransactionResult.Aborted
    }

    private fun failed(queued: List<Queued<*>>, failure: ClientFailure): TransactionResult<Nothing> {
        queued.forEach { entry -> entry.settle(Outcome.Failure(failure)) }
        return TransactionResult.Failed(failure)
    }

    private fun <R> Queued<R>.settled(reply: Reply) {
        settle(Replies.decoded(command, reply, scoped.diagnostics))
    }

    private fun <R> ended(): Outcome<R, ClientFailure> =
        Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.ScopeEnded))

    private companion object {
        private const val MULTI: String = "MULTI"
        private const val EXEC: String = "EXEC"
        private const val UNWATCH: String = "UNWATCH"
    }
}
