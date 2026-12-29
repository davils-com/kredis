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

package com.davils.kredis.core

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.environment
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.command
import com.davils.kredis.core.connection.DedicatedConnection
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Exclusive
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.execution.Scoped
import com.davils.kredis.core.execution.Transaction
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.connection.ConnectionFactory
import com.davils.kredis.core.internal.connection.ConnectionFan
import com.davils.kredis.core.internal.connection.ConnectionWiring
import com.davils.kredis.core.internal.execution.Refusals
import com.davils.kredis.core.internal.execution.Shared
import com.davils.kredis.core.internal.pool.ConnectionPool
import com.davils.kredis.core.internal.pool.PooledConnection
import com.davils.kredis.core.internal.replica.Replica
import com.davils.kredis.core.internal.replica.Router
import com.davils.kredis.core.internal.resilience.Guards
import com.davils.kredis.core.internal.telemetry.ConnectionGauges
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.telemetry.HealthJudge
import com.davils.kredis.core.internal.telemetry.Telemetry
import com.davils.kredis.core.internal.tracking.Tracker
import com.davils.kredis.core.internal.transport.TransportApi
import com.davils.kredis.core.internal.transport.nio.SystemResolver
import com.davils.kredis.core.tracking.Invalidation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

/**
 * A Redis client. Plain commands and pipelines share the multiplexed connections of the client, transactions and
 * exclusive scopes borrow a connection of the pool, and read-only commands may run on replicas. Every call suspends,
 * never blocks a thread and returns an `Outcome` with a [ClientFailure] instead of throwing; every call is guarded by
 * the resilience of the client and reported through its telemetry. A client is safe to use from many coroutines at
 * once. It runs every coroutine in a child of the scope it was built with and on its dispatcher, and closing it or
 * cancelling that scope ends them.
 *
 * @property configuration the configuration of the client.
 * @param transport opens the connections.
 * @param parent the scope the coroutines of the client run in, as children.
 * @property dispatcher the dispatcher every coroutine of the client runs on; for the modules of Kredis.
 * @since 1.0.0
 */
public class Client internal constructor(
    public val configuration: ClientConfiguration,
    private val transport: TransportApi,
    parent: CoroutineScope,
    @property:DavilsInternal public val dispatcher: CoroutineDispatcher,
) : BlockingCommands, HealthIndicator, AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])

    private val scope = CoroutineScope(parent.coroutineContext + job + dispatcher)

    private val mutableState = MutableStateFlow(ClientState.Created)

    private val inFlight = MutableStateFlow(0)

    private val diagnostics = Diagnostics(configuration.telemetry.isDiagnosticsEnabled)

    private val telemetry = Telemetry(configuration)

    private val guards = Guards(configuration, resilienceEnvironment())

    private val tracker: Tracker? = Tracker(scope).takeIf { configuration.tracking.isEnabled }

    private val wiring = ConnectionWiring(
        resolver = configuration.connection.resolver ?: SystemResolver(dispatcher),
        listener = telemetry,
        observer = telemetry,
    )

    private val factory = factoryOf(configuration.endpoint.address)

    private val primary = ConnectionFan(
        size = configuration.connection.multiplexing,
        factory = factory,
        isTracked = tracker != null,
        onOpened = ::opened,
    )

    private val router = Router(
        primary = primary,
        replicas = configuration.replicas.addresses.map { address ->
            Replica(
                ConnectionFan(
                    size = configuration.connection.multiplexing,
                    factory = factoryOf(address),
                    isTracked = false,
                ),
            )
        },
        readFrom = configuration.replicas.readFrom,
        onChanged = telemetry::replica,
    )

    private val shared = Shared(
        router = router,
        primary = primary,
        guards = guards,
        telemetry = telemetry,
        diagnostics = diagnostics,
    )

    private val pool = ConnectionPool(configuration.pool, factory, configuration.telemetry.timeSource)

    private val dedicatedConnections = ConcurrentLinkedQueue<Connection>()

    internal val dedicatedCount: Int get() = dedicatedConnections.size

    /**
     * The lifecycle of the client.
     *
     * @since 1.0.0
     */
    public val state: StateFlow<ClientState> = mutableState.asStateFlow()

    /**
     * What a near cache must forget, while client tracking is on; an empty flow otherwise. A subscriber that falls
     * behind is told [Invalidation.Everything].
     *
     * @since 1.0.0
     */
    @DavilsInternal
    public val invalidations: Flow<Invalidation> = invalidationsOf(tracker)

    init {
        telemetry.whenDropped { tracker?.dropped() }
        Maintenance(
            scope = scope,
            configuration = configuration,
            pool = pool,
            router = router,
            telemetry = telemetry,
            connections = ::living,
            gauges = Gauges(),
            reauthenticate = ::reauthenticate,
        ).start()
        job.invokeOnCompletion { telemetry.released() }
    }

    /**
     * Opens every multiplexed connection to the primary now instead of with the first call.
     *
     * @return what the server told about itself, or why a connection could not be opened.
     * @since 1.0.0
     */
    public suspend fun connect(): Outcome<ServerInfo, ClientFailure> {
        if (state.value == ClientState.Closed) return Outcome.Failure(ClientFailure.Closed)
        val opened = primary.all()
        val failure = opened.firstNotNullOfOrNull { result -> result.failureOrNull() }
        return failure?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(infoOf(opened))
    }

    /**
     * Runs [command] on a multiplexed connection, a read-only one on a replica where the replicas allow it. A command
     * that blocks or changes the state of its connection is refused here; it belongs into [exclusive].
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = admitted {
        val refusal = Refusals.ofShared(command)
        refusal?.let { found -> Outcome.Failure(found) } ?: shared.single(command)
    }

    /**
     * Runs the blocking [command] on a connection of the pool of its own, as [exclusive] lends it, and hands back its
     * result; it waits for the timeout of [command] on top of the command timeout. It is never tried again, since a
     * blocking command such as `BLPOP` usually changes data, and the connection goes back into the pool afterwards.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why no connection could be borrowed or the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val leased = exclusive { block(command) }
        return leased.flatMap { result -> result }
    }

    /**
     * Writes `ASKING` and [command] back to back on one multiplexed connection to the primary and hands back the
     * result of [command], for a cluster that follows an `ASK` redirect: the server serves a slot it imports only to
     * the command right after `ASKING` on the same connection. Nothing else is written between the two, so the
     * connection stays shared. [command] follows the rules of [execute], so a blocking or stateful one is refused,
     * and the pair is tried again as the safety of [command] allows. It never runs on a replica.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply of [command], or why `ASKING` or [command] failed.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun <R> asking(command: Command<R>): Outcome<R, ClientFailure> = admitted {
        val refusal = Refusals.ofShared(command)
        refusal?.let { found -> Outcome.Failure(found) } ?: shared.asking(command)
    }

    /**
     * Writes the commands [block] queues in one batch on a multiplexed connection and settles every queued result
     * once the replies arrived. A pipeline is no transaction: other calls may run between its commands. It is tried
     * again only as the weakest safety of its commands allows, and it holds at most [Limits.MAX_PIPELINE_COMMANDS].
     *
     * @param T the type of the value of the block.
     * @param block queues the commands.
     * @return the value of [block], or why the batch failed; every queued command then settles the same failure.
     * @since 1.0.0
     */
    public suspend fun <T> pipeline(block: Pipeline.() -> T): Outcome<T, ClientFailure> = admitted {
        val pipeline = Pipeline()
        val value = pipeline.block()
        shared.pipelined(pipeline).map { value }
    }

    /**
     * Lends [block] a connection of the pool of its own, for blocking commands and for commands that must follow one
     * another on one connection.
     *
     * @param R the type of the value of the block.
     * @param block the block.
     * @return the value of [block], or why no connection could be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> exclusive(block: suspend Exclusive.() -> R): Outcome<R, ClientFailure> = admitted {
        leased { pooled ->
            val exclusive = Exclusive(Scoped(pooled.connection, configuration.connection.commandTimeout, diagnostics))
            try {
                val value = exclusive.block()
                exclusive.complete()
                Outcome.Success(value)
            } finally {
                pool.release(pooled, exclusive.end())
            }
        }
    }

    /**
     * Runs an optimistic transaction on a connection of the pool.
     *
     * @param R the type of the value of the block.
     * @param block the block, which watches keys, reads and commits once.
     * @return the value of [block], or why no connection could be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> transaction(block: suspend Transaction.() -> R): Outcome<R, ClientFailure> = admitted {
        leased { pooled ->
            val transaction = Transaction(
                Scoped(pooled.connection, configuration.connection.commandTimeout, diagnostics),
            )
            try {
                val value = transaction.block()
                transaction.finish()
                Outcome.Success(value)
            } finally {
                pool.release(pooled, transaction.isReusable)
            }
        }
    }

    /**
     * Opens a connection of its own to the primary, for the modules of Kredis that change the state of a connection.
     *
     * @param isSubscriber whether the connection carries subscriptions of Pub/Sub; on RESP2 its arrays of messages
     *   and confirmations then arrive as push messages, as RESP3 sends them.
     * @return the connection, which the caller closes.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun dedicated(isSubscriber: Boolean = false): Outcome<DedicatedConnection, ClientFailure> =
        admitted {
            factory.open(isListened = true).map { connection ->
                if (isSubscriber) connection.subscribe()
                dedicatedConnections += connection
                connection.whenEnded { dedicatedConnections.remove(connection) }
                DedicatedConnection(connection, diagnostics)
            }
        }

    /**
     * Waits until no call of the client is running.
     *
     * @param timeout how long to wait at most.
     * @return whether the client became idle in time.
     * @since 1.0.0
     */
    public suspend fun drain(timeout: Duration): Boolean {
        val drained = withTimeoutOrNull(timeout) { inFlight.first { count -> count == 0 } }
        return drained != null
    }

    /**
     * Closes every connection and ends every coroutine of the client; calls that are still running fail with
     * [ClientFailure.Closed]. Closing twice does nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        val previous = mutableState.getAndUpdate { ClientState.Closed }
        if (previous == ClientState.Closed) return
        primary.close()
        router.replicas.forEach { replica -> replica.fan.close() }
        pool.close()
        dedicatedConnections.forEach(Connection::close)
        scope.cancel()
        telemetry.closed()
    }

    /**
     * The health of the client: down when it is closed, when the primary cannot be reached or when the client
     * certificate expired; degraded when a circuit breaker is open, a replica does not serve or the client certificate
     * expires within 14 days; up otherwise. An idle client stays up.
     *
     * @return the health.
     * @since 1.0.0
     */
    override suspend fun check(): Health {
        val isUnreachable = !primary.isOpen && telemetry.lastOpenFailure != null
        return HealthJudge.judged(
            configuration = configuration,
            isClosed = state.value == ClientState.Closed,
            isUnreachable = isUnreachable,
            isDegraded = guards.breakers.any { breaker -> !breaker.state.isPermitting } || router.isShort,
        )
    }

    override fun toString(): String = "Client(${configuration.name}, ${configuration.endpoint}, ${state.value})"

    private inline fun <R> admitted(block: () -> Outcome<R, ClientFailure>): Outcome<R, ClientFailure> {
        if (state.value == ClientState.Closed) return Outcome.Failure(ClientFailure.Closed)
        inFlight.update { count -> count + 1 }
        try {
            return block()
        } finally {
            inFlight.update { count -> count - 1 }
        }
    }

    private suspend fun <R> leased(
        block: suspend (PooledConnection) -> Outcome<R, ClientFailure>,
    ): Outcome<R, ClientFailure> = when (val pooled = pool.borrow()) {
        is Outcome.Success -> block(pooled.value)
        is Outcome.Failure -> pooled
    }

    private fun infoOf(opened: List<Outcome<Connection, ClientFailure>>): ServerInfo {
        val connection = opened.firstNotNullOf { result -> result.getOrNull() }
        return checkNotNull(connection.info)
    }

    private fun opened(connection: Connection) {
        mutableState.compareAndSet(expect = ClientState.Created, update = ClientState.Ready)
        tracker?.follow(connection)
    }

    private suspend fun reauthenticate() {
        val connections = living()
        val reauthenticated = coroutineScope {
            val attempts = connections.map { connection -> async { factory.reauthenticate(connection) } }
            val pooled = async { pool.maintained(factory::reauthenticate) }
            attempts.awaitAll() + pooled.await()
        }
        telemetry.reauthenticated(reauthenticated.count { isReauthenticated -> isReauthenticated })
    }

    private fun living(): List<Connection> {
        dedicatedConnections.removeIf { connection -> !connection.isOpen }
        val replicas = router.replicas.flatMap { replica -> replica.fan.connections }
        return primary.connections + replicas + dedicatedConnections
    }

    private fun invalidationsOf(found: Tracker?): Flow<Invalidation> {
        if (found == null) return emptyFlow()
        return found.invalidations
    }

    private fun factoryOf(address: ServerAddress): ConnectionFactory = ConnectionFactory(
        configuration = configuration,
        address = address,
        transport = transport,
        scope = scope,
        guard = guards.connect,
        wiring = wiring,
    )

    private fun resilienceEnvironment(): Environment = environment {
        timeSource = configuration.telemetry.timeSource
        tracer = configuration.telemetry.tracer
        configuration.telemetry.meters?.let { registry -> meters(registry) }
        configuration.telemetry.events?.let { bus -> events(bus) }
        scope(scope)
    }

    private inner class Gauges : ConnectionGauges {
        override val shared: Int get() = primary.connections.count(Connection::isOpen)

        override val pooled: Int get() = pool.size

        override val inUse: Int get() = pool.inUse

        override val dedicated: Int get() = dedicatedConnections.count(Connection::isOpen)
    }
}
