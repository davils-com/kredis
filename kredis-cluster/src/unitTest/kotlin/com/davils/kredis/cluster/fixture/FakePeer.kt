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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kredis.cluster.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.internal.Peer
import com.davils.kredis.cluster.internal.TransactionScope
import com.davils.kredis.cluster.internal.settleFailed
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class FakePeer(
    override val address: ServerAddress,
    override val client: Client,
    override val isTls: Boolean,
    private val cluster: FakeCluster,
) : Peer {
    private val recorded = ConcurrentLinkedQueue<String>()

    private val askings = AtomicInt(0)

    private val readings = AtomicInt(0)

    private val batches = AtomicInt(0)

    private val closed = AtomicBoolean(false)

    @Volatile
    var pipelineFailure: ClientFailure? = null

    @Volatile
    var commitResult: TransactionResult<Unit>? = null

    val commands: List<String> get() = recorded.toList()

    val asked: Int get() = askings.load()

    val reads: Int get() = readings.load()

    val pipelines: Int get() = batches.load()

    val isClosed: Boolean get() = closed.load()

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        val stall = cluster.stallOf(address) ?: return answered(command, isAsking = false, isReplica = false)
        delay(stall)
        return Outcome.Failure(DOWN)
    }

    override suspend fun <R> asking(command: Command<R>): Outcome<R, ClientFailure> {
        askings.incrementAndFetch()
        return answered(command, isAsking = true, isReplica = false)
    }

    override suspend fun <R> read(command: Command<R>): Outcome<R, ClientFailure> {
        readings.incrementAndFetch()
        return answered(command, isAsking = false, isReplica = true)
    }

    override suspend fun pipeline(entries: List<Queued<*>>): Outcome<Unit, ClientFailure> {
        batches.incrementAndFetch()
        val failure = pipelineFailure ?: DOWN.takeIf { cluster.isDown(address) }
        if (failure != null) {
            entries.forEach { entry -> entry.settleFailed(failure) }
            return Outcome.Failure(failure)
        }
        entries.forEach { entry -> settled(entry) }
        return Outcome.Success(Unit)
    }

    override suspend fun <R> transaction(block: suspend (TransactionScope) -> R): Outcome<R, ClientFailure> {
        if (cluster.isDown(address)) return Outcome.Failure(DOWN)
        return Outcome.Success(block(Transaction()))
    }

    override suspend fun <R> exclusive(block: suspend (BlockingCommands) -> R): Outcome<R, ClientFailure> {
        if (cluster.isDown(address)) return Outcome.Failure(DOWN)
        return Outcome.Success(block(Exclusive()))
    }

    override suspend fun drain(timeout: Duration): Boolean = client.drain(timeout)

    override fun close() {
        closed.store(true)
    }

    private fun <R> primary(command: Command<R>): Outcome<R, ClientFailure> =
        answered(command, isAsking = false, isReplica = false)

    private suspend fun <R> settled(entry: Queued<R>) {
        entry.settle(execute(entry.command))
    }

    private fun <R> answered(command: Command<R>, isAsking: Boolean, isReplica: Boolean): Outcome<R, ClientFailure> {
        recorded += command.label
        if (cluster.isDown(address)) return Outcome.Failure(DOWN)
        return decoded(
            command,
            cluster.answer(address = address, command = command, isAsking = isAsking, isReplica = isReplica),
        )
    }

    private inner class Transaction : TransactionScope {
        override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = primary(command)

        override suspend fun watch(keys: Collection<Key>): Outcome<Unit, ClientFailure> {
            recorded += WATCH
            return Outcome.Success(Unit)
        }

        override suspend fun commit(entries: List<Queued<*>>): TransactionResult<Unit> {
            recorded += MULTI
            val result = commitResult ?: TransactionResult.Committed(Unit)
            if (result is TransactionResult.Committed) entries.forEach { entry -> settled(entry) }
            return result
        }
    }

    private inner class Exclusive : BlockingCommands {
        override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = primary(command)

        override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> =
            primary(command.command)
    }

    companion object {
        const val WATCH: String = "WATCH"
        const val MULTI: String = "MULTI"

        val DOWN: ClientFailure = ClientFailure.Connection(Phase.Connect)

        fun <R> decoded(command: Command<R>, reply: Reply): Outcome<R, ClientFailure> {
            if (reply is Reply.Error) {
                return Outcome.Failure(ClientFailure.Server(code = reply.code, diagnostic = null, detail = reply.text))
            }
            return when (val result = command.decoder.decode(reply)) {
                is DecodeResult.Decoded -> Outcome.Success(result.value)

                is DecodeResult.Rejected -> Outcome.Failure(
                    ClientFailure.Decode(command = command.label, diagnostic = result.reason),
                )
            }
        }
    }
}
