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

package com.davils.kredis.sentinel

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.core.Client
import com.davils.kredis.core.Ticker
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Exclusive
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.execution.Transaction
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.internal.DataPeer
import com.davils.kredis.sentinel.internal.Discovery
import com.davils.kredis.sentinel.internal.PeerConnector
import com.davils.kredis.sentinel.internal.Telemetry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

/**
 * A client of a primary that Redis Sentinel monitors. The sentinels are asked for the primary with
 * `SENTINEL GET-MASTER-ADDR-BY-NAME`, and the primary they name is followed only once `ROLE` confirms it; the other
 * sentinels are learned from `SENTINEL SENTINELS`, up to [SentinelBuilder.MAX_SENTINELS]. The primary is a `Client`
 * of `kredis-core`, built from the template of [SentinelBuilder.node] with the replicas `SENTINEL REPLICAS` reports as
 * linked, so pipelines, transactions, exclusive scopes, replica reads, resilience and telemetry work as they do there.
 *
 * The primary is looked up again right away, on [SentinelConfiguration.refreshInterval], when a sentinel announces
 * `+switch-master`, when a connection broke and when the primary answers `READONLY`; a command that the old primary
 * refused with `READONLY` was not run and is sent once more to the new one. While no sentinel names a primary that
 * confirms its role, a call fails with `ClientFailure.Unavailable` of [UnavailableReason.NoPrimary], unless a sentinel
 * could not be reached at all, which fails with its own failure. The previous client is closed once its calls
 * drained. A client of Sentinel is safe to use from many coroutines at once; it runs every coroutine in a child
 * of the scope it was built with, and closing it or cancelling that scope ends them.
 *
 * @property configuration the configuration.
 * @param connector opens the clients of the sentinels and of the primary.
 * @param parent the scope the coroutines run in, as children.
 * @param dispatcher the dispatcher every coroutine runs on.
 * @since 1.0.0
 */
public class Sentinel internal constructor(
    public val configuration: SentinelConfiguration,
    connector: PeerConnector,
    parent: CoroutineScope,
    dispatcher: CoroutineDispatcher,
) : BlockingCommands, HealthIndicator, AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])

    private val scope = CoroutineScope(parent.coroutineContext + job + dispatcher)

    private val closed = AtomicBoolean(false)

    private val telemetry = Telemetry(configuration)

    private val discovery = Discovery(
        configuration = configuration,
        connector = connector,
        telemetry = telemetry,
        scope = scope,
    )

    /**
     * The address of the primary the client follows, after the address map, or `null` before the first one was found.
     *
     * @since 1.0.0
     */
    public val primary: StateFlow<ServerAddress?> = discovery.primary

    /**
     * Whether the client was closed.
     *
     * @since 1.0.0
     */
    public val isClosed: Boolean get() = closed.load()

    init {
        Ticker.start(
            scope = scope,
            interval = configuration.refreshInterval,
            initialDelay = Duration.ZERO,
            onFailure = { cause -> telemetry.unexpected(Telemetry.DISCOVERY, cause) },
        ) { discovery.resolve() }
    }

    /**
     * Asks the sentinels for the primary now, one after the other until one names a primary that confirms its role.
     *
     * @return the address of the primary, or the failure of the last attempt.
     * @since 1.0.0
     */
    public suspend fun refresh(): Outcome<ServerAddress, ClientFailure> = admitted {
        discovery.resolve().map(DataPeer::primary)
    }

    /**
     * Runs [command] on the primary, or on a replica as [SentinelConfiguration.readFrom] decides; with
     * [ReadFrom.Replica] a read fails with [UnsupportedReason.NoReplica] while the sentinels report no linked replica.
     * A command that the primary refused with `READONLY` runs once more on the primary the sentinels name then.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = admitted {
        followed { peer -> executed(peer, command) }
    }

    /**
     * Runs the blocking [command] on a connection of the pool of the primary, as [exclusive] lends it, and hands back
     * its result. It is never tried again, not even after the primary refused it with `READONLY`.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why no primary was found, no connection could be borrowed or the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> = admitted {
        followed { peer -> blocked(peer, command) }
    }

    /**
     * Writes the commands [block] queues in one batch to the primary, as a pipeline of `kredis-core` does.
     *
     * @param T the type of the value of the block.
     * @param block queues the commands.
     * @return the value of [block], or why the batch failed.
     * @since 1.0.0
     */
    public suspend fun <T> pipeline(block: Pipeline.() -> T): Outcome<T, ClientFailure> = admitted {
        followed { peer -> peer.pipeline(block).onFailure(::observed) }
    }

    /**
     * Runs an optimistic transaction on a connection of the pool of the primary; it is never tried again.
     *
     * @param R the type of the value of the block.
     * @param block the block, which watches keys, reads and commits once.
     * @return the value of [block], or why no connection could be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> transaction(block: suspend Transaction.() -> R): Outcome<R, ClientFailure> = admitted {
        followed { peer -> peer.transaction(block).onFailure(::observed) }
    }

    /**
     * Lends [block] a connection of the pool of the primary, for blocking commands and for commands that must follow
     * one another on one connection.
     *
     * @param R the type of the value of the block.
     * @param block the block.
     * @return the value of [block], or why no connection could be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> exclusive(block: suspend Exclusive.() -> R): Outcome<R, ClientFailure> = admitted {
        followed { peer -> peer.exclusive(block).onFailure(::observed) }
    }

    /**
     * The client of the primary the sentinels named, for the modules of Kredis that need a client of their own, such
     * as Pub/Sub. It belongs to this client, which closes it after a failover.
     *
     * @return the client, or why no primary was found.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun client(): Outcome<Client, ClientFailure> = admitted { discovery.peer().map(DataPeer::client) }

    /**
     * Waits until no call runs on the client of the current primary, for at most [timeout]. New calls are still
     * admitted, so the caller stops issuing them first; a sentinel that never found a primary is idle.
     *
     * @param timeout how long to wait at most.
     * @return whether the client of the primary became idle in time.
     * @since 1.0.0
     */
    public suspend fun drain(timeout: Duration): Boolean = discovery.followed?.run { client.drain(timeout) } != false

    /**
     * Closes the clients of the sentinels and of the primary and ends every coroutine; later calls fail with
     * [ClientFailure.Closed]. Closing twice does nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        scope.cancel()
        discovery.close()
        telemetry.closed()
    }

    /**
     * The health: down when the client is closed or no primary was ever found; the health of the client of the primary
     * otherwise, degraded at most when the last lookup failed.
     *
     * @return the health.
     * @since 1.0.0
     */
    override suspend fun check(): Health {
        val isUnreachable = discovery.followed == null && discovery.hasFailed
        val down = DOWN.takeIf { closed.load() } ?: UNREACHABLE.takeIf { isUnreachable }
        return down ?: followedHealth()
    }

    override fun toString(): String {
        val state = CLOSED.takeIf { isClosed } ?: OPEN
        return "Sentinel(${configuration.name}, primary=${primary.value ?: UNKNOWN}, " +
            "${discovery.sentinelCount} sentinels, $state)"
    }

    private suspend fun followedHealth(): Health {
        val health = discovery.followed?.check() ?: Health.Up
        return DEGRADED.takeIf { discovery.hasFailed && health == Health.Up } ?: health
    }

    private inline fun <R> admitted(block: () -> Outcome<R, ClientFailure>): Outcome<R, ClientFailure> {
        if (closed.load()) return Outcome.Failure(ClientFailure.Closed)
        return block()
    }

    private suspend inline fun <R> followed(
        block: (DataPeer) -> Outcome<R, ClientFailure>,
    ): Outcome<R, ClientFailure> = when (val peer = discovery.peer()) {
        is Outcome.Success -> block(peer.value)
        is Outcome.Failure -> peer
    }

    private suspend fun <R> blocked(peer: DataPeer, command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val leased = peer.exclusive { block(command) }
        return leased.flatMap { result -> result }.onFailure(::observed)
    }

    private suspend fun <R> executed(peer: DataPeer, command: Command<R>): Outcome<R, ClientFailure> {
        val isReplicaRead = configuration.readFrom == ReadFrom.Replica && command.safety == Safety.ReadOnly
        if (isReplicaRead && peer.replicas.isEmpty()) return Outcome.Failure(NO_REPLICA)
        val result = peer.execute(command).onFailure(::observed)
        return retried(peer, command, result)
    }

    private suspend fun <R> retried(
        stale: DataPeer,
        command: Command<R>,
        result: Outcome<R, ClientFailure>,
    ): Outcome<R, ClientFailure> {
        val fresh = freshAfter(stale, result) ?: return result
        return fresh.execute(command)
    }

    private suspend fun freshAfter(stale: DataPeer, result: Outcome<*, ClientFailure>): DataPeer? {
        val isDemoted = (result.failureOrNull() as? ClientFailure.Server)?.code == ErrorCode.ReadOnly
        if (!isDemoted) return null
        val resolved = discovery.resolve().getOrNull()
        return resolved?.takeIf { peer -> peer !== stale }
    }

    private fun observed(failure: ClientFailure) {
        if (failure is ClientFailure.Connection) discovery.requestRefresh()
    }

    private companion object {
        private const val UNKNOWN: String = "unknown"
        private const val CLOSED: String = "closed"
        private const val OPEN: String = "open"
        private val NO_REPLICA: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.NoReplica)
        private val DOWN: Health = Health.down(ReasonCode.Reported)
        private val UNREACHABLE: Health = Health.down(ReasonCode.CheckFailed)
        private val DEGRADED: Health = Health.degraded(ReasonCode.StateMatched)
    }
}
