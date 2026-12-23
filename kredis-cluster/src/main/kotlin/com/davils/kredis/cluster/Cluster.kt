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

package com.davils.kredis.cluster

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.cluster.execution.SlotExclusive
import com.davils.kredis.cluster.execution.SlotTransaction
import com.davils.kredis.cluster.internal.Batcher
import com.davils.kredis.cluster.internal.Discovery
import com.davils.kredis.cluster.internal.Peer
import com.davils.kredis.cluster.internal.PeerConnector
import com.davils.kredis.cluster.internal.Peers
import com.davils.kredis.cluster.internal.Router
import com.davils.kredis.cluster.internal.Telemetry
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.Client
import com.davils.kredis.core.Limits
import com.davils.kredis.core.Ticker
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.replica.ReadFrom
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * A client of Redis Cluster. Every node of the cluster is reached through a `Client` of `kredis-core` of its own,
 * built from the template of [ClusterBuilder.node], so TLS, credentials, pools, resilience and telemetry apply per
 * node. A command goes to the primary that serves the hash slot of its keys, as [Slots] computes it, a command without
 * keys to any primary in turn; a command whose keys span several slots is refused with
 * [UnsupportedReason.CrossSlot] and never fanned out. `SCAN` without keys is refused the same way, because its
 * cursor belongs to the node that handed it out and a walk that went to the next primary in turn would mix the
 * cursors of different nodes; walk the keys of a cluster with [eachPrimary], which runs `Scans.keys` once per primary
 * with a cursor of its own. `MOVED` and `ASK` redirects are followed up to [ClusterConfiguration.maxRedirects] times,
 * and only to a node of the known topology or to an address the address map rewrites, after one refresh of the
 * topology at most; any other redirect fails with the redirect itself. A slot that no node serves fails with
 * `ClientFailure.Unavailable` of [UnavailableReason.SlotUnserved] without being sent.
 *
 * The topology is read from `CLUSTER SHARDS` right away, on [ClusterConfiguration.refreshInterval], after every
 * `MOVED` and after a node could not be reached; the refreshes such failures ask for are at least
 * [ClusterConfiguration.minRefreshInterval] apart, and every refresh ends after
 * [ClusterConfiguration.refreshTimeout]. A node that leaves the topology is drained for up to five seconds
 * before its client is closed, so calls in flight on it finish. Read-only commands with keys run on replicas as
 * [ClusterConfiguration.readFrom] decides. A cluster is safe to use from many coroutines at once; it runs every
 * coroutine in a child of the scope it was built with, and closing it or cancelling that scope ends them.
 *
 * @property configuration the configuration of the cluster.
 * @param connector opens the client of a node.
 * @param parent the scope the coroutines of the cluster run in, as children.
 * @param dispatcher the dispatcher every coroutine of the cluster runs on.
 * @since 1.0.0
 */
public class Cluster internal constructor(
    public val configuration: ClusterConfiguration,
    connector: PeerConnector,
    parent: CoroutineScope,
    dispatcher: CoroutineDispatcher,
) : BlockingCommands, HealthIndicator, AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])

    private val scope = CoroutineScope(parent.coroutineContext + job + dispatcher)

    private val closed = AtomicBoolean(false)

    private val telemetry = Telemetry(configuration)

    private val peers = Peers(connector = connector, scope = scope, retireTimeout = RETIRE_TIMEOUT)

    private val calls = MutableStateFlow(0)

    private val discovery = Discovery(
        configuration = configuration,
        peers = peers,
        telemetry = telemetry,
        scope = scope,
    )

    private val router = Router(
        configuration = configuration,
        peers = peers,
        discovery = discovery,
        telemetry = telemetry,
    )

    private val batcher = Batcher(router, peers)

    /**
     * The topology as the last successful refresh found it, with the addresses after the address map; [Topology.EMPTY]
     * before the first one.
     *
     * @since 1.0.0
     */
    public val topology: StateFlow<Topology> = discovery.topology

    /**
     * Whether the cluster was closed.
     *
     * @since 1.0.0
     */
    public val isClosed: Boolean get() = closed.load()

    init {
        configuration.seeds.forEach(peers::at)
        Ticker.start(
            scope = scope,
            interval = configuration.refreshInterval,
            initialDelay = Duration.ZERO,
            onFailure = { cause -> telemetry.unexpected(Telemetry.DISCOVERY, cause) },
        ) { discovery.refresh() }
    }

    /**
     * Reads the topology from `CLUSTER SHARDS` now, asking the first known primary, then the seeds and then the other
     * known nodes until one answers, within [ClusterConfiguration.refreshTimeout] in all. A topology answer that is
     * malformed or exceeds the limits is refused as a whole and the previous topology stays.
     *
     * @return the topology, or the failure of the last node that was asked.
     * @since 1.0.0
     */
    public suspend fun refresh(): Outcome<Topology, ClientFailure> = admitted { discovery.refresh() }

    /**
     * Runs [command] on the node that serves the slot of its keys, following redirects. A read-only command may run on
     * a replica of that slot as [ClusterConfiguration.readFrom] decides; [ReadFrom.PreferReplica] falls back to the
     * primary when no replica serves, [ReadFrom.Replica] fails with [UnsupportedReason.NoReplica] then. Every other
     * rule of the client of the node applies, so a blocking or stateful command is refused here and belongs into
     * [exclusive].
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = admitted {
        router.execute(command)
    }

    /**
     * Runs the blocking [command] on a connection of the pool of the primary that serves the slot of its keys, a
     * command without keys on any primary, as [exclusive] lends it, and hands back its result. A command whose keys
     * span several slots is refused with [UnsupportedReason.CrossSlot]. It is neither tried again nor redirected; a
     * `MOVED` refreshes the topology for the next call.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why no connection of the node could be borrowed or the command failed.
     * @since 1.0.0
     */
    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> = admitted {
        router.blocked(command)
    }

    /**
     * Sends the commands [block] queues as one pipeline per node, to all nodes at once, and settles every queued
     * result once the nodes answered. A command goes to the primary of the slot of its keys, a command without keys to
     * one primary; a command whose keys span several slots settles [UnsupportedReason.CrossSlot], one whose slot no
     * node serves [UnavailableReason.SlotUnserved], and a command that is redirected is sent again on its own to where
     * the redirect points, within the same limits as [execute]. A pipeline is no transaction and spans nodes; it holds
     * at most [Limits.MAX_PIPELINE_COMMANDS] commands, and the pipeline of every node follows the rules of its client.
     *
     * @param T the type of the value of the block.
     * @param block queues the commands.
     * @return the value of [block], or the failure of the first node whose pipeline failed as a whole; every queued
     *   command settles its own result either way.
     * @since 1.0.0
     */
    public suspend fun <T> pipeline(block: Pipeline.() -> T): Outcome<T, ClientFailure> = admitted {
        val pipeline = Pipeline()
        val value = pipeline.block()
        batcher.run(pipeline.queued).map { value }
    }

    /**
     * Runs an optimistic transaction on the primary that serves the slot of [key]. Every command and every key of the
     * transaction must lie in that slot or have no key; others are refused with [UnsupportedReason.CrossSlot]. Use a
     * hash tag, such as `{user:1}.name` and `{user:1}.email`, to keep keys in one slot. A transaction is never tried
     * again or redirected; a `MOVED` inside it refreshes the topology for the next one.
     *
     * @param R the type of the value of the block.
     * @param key the key whose slot the transaction is pinned to.
     * @param block the block, which watches keys, reads and commits once.
     * @return the value of [block], or why no connection of the node could be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> transaction(key: Key, block: suspend SlotTransaction.() -> R): Outcome<R, ClientFailure> =
        admitted {
            val slot = Slots.of(key)
            pinned(
                slot,
            ) { peer -> peer.transaction { scope -> SlotTransaction(slot, scope, router::observed).block() } }
        }

    /**
     * Lends [block] a connection of the pool of the primary that serves the slot of [key], for blocking commands and
     * for commands that must follow one another on one connection. Every command must lie in that slot or have no
     * key; others are refused with [UnsupportedReason.CrossSlot].
     *
     * @param R the type of the value of the block.
     * @param key the key whose slot the scope is pinned to.
     * @param block the block.
     * @return the value of [block], or why no connection of the node could be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> exclusive(key: Key, block: suspend SlotExclusive.() -> R): Outcome<R, ClientFailure> =
        admitted {
            val slot = Slots.of(key)
            pinned(slot) { peer -> peer.exclusive { scope -> SlotExclusive(slot, scope, router::observed).block() } }
        }

    /**
     * The client of the primary that serves [slot], for the modules of Kredis that route by slot themselves, such as
     * sharded Pub/Sub. The client belongs to the cluster, which closes it; it may be closed when the topology no
     * longer lists its node.
     *
     * @param slot the slot, from 0 to [Slots.COUNT] minus 1.
     * @return the client, or why no node serves the slot.
     * @throws IllegalArgumentException if [slot] is not a slot.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun nodeFor(slot: Int): Outcome<Client, ClientFailure> {
        require(slot in 0 until Slots.COUNT) { "A slot is between 0 and ${Slots.COUNT - 1}" }
        return admitted {
            val route = router.routeOf(slot)
            route?.let { found -> Outcome.Success(peers.at(found.primary).client) } ?: Outcome.Failure(Router.UNSERVED)
        }
    }

    /**
     * The client of the primary that serves the slot of [key], as [nodeFor] finds it.
     *
     * @param key the key.
     * @return the client, or why no node serves the slot.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun clientFor(key: Key): Outcome<Client, ClientFailure> = nodeFor(Slots.of(key))

    /**
     * Lends [block] a connection of the pool of every primary of the current topology in turn, for work that must run
     * on each node on its own, such as a walk of the keys of the cluster: `Scans.keys` inside [block] walks the keys of
     * one primary with a cursor of that node. A command with keys inside [block] runs on that primary unchecked, so
     * the block keeps to commands without keys. The primaries are visited one after another, in the order of the
     * topology, and the first failure ends the visit.
     *
     * @param R the type of the value of the block.
     * @param block the block, called once per primary.
     * @return the values of [block] in the order of the primaries, or why the topology could not be read or a
     *   connection of a primary could not be borrowed.
     * @since 1.0.0
     */
    public suspend fun <R> eachPrimary(block: suspend (BlockingCommands) -> R): Outcome<List<R>, ClientFailure> =
        admitted {
            val primaries = discovery.ensured().primaries
            var visited: Outcome<List<R>, ClientFailure> = Outcome.Success(emptyList())
            for (primary in primaries) {
                val done = visited.getOrNull() ?: break
                val peer = peers.at(primary)
                val visit = peer.exclusive { scope -> block(scope) }.onFailure(router::observed)
                visited = visit.map { value -> done + value }
            }
            visited.takeUnless { primaries.isEmpty() } ?: Outcome.Failure(Router.UNSERVED)
        }

    /**
     * Waits until no call of the cluster runs any more and no call runs on the client of any node, for at most
     * [timeout] in all. A call counts from the moment the cluster admits it until it returns, so a call between two
     * nodes, such as one that follows a redirect or falls back from a replica to the primary, is waited for as well.
     * New calls are still admitted, so the caller stops issuing them first.
     *
     * @param timeout how long to wait at most.
     * @return whether the cluster and every node became idle in time.
     * @since 1.0.0
     */
    public suspend fun drain(timeout: Duration): Boolean = coroutineScope {
        val started = TimeSource.Monotonic.markNow()
        val isQuiet = withTimeoutOrNull(timeout) { calls.first { count -> count == 0 } } != null
        val left = (timeout - started.elapsedNow()).coerceAtLeast(Duration.ZERO)
        val drains = peers.all().map { peer -> async { peer.drain(left) } }
        val isIdle = drains.awaitAll().all { isDrained -> isDrained }
        isQuiet && isIdle
    }

    /**
     * Closes the client of every node and ends every coroutine of the cluster; later calls fail with
     * [ClientFailure.Closed]. Closing twice does nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        scope.cancel()
        peers.close()
        telemetry.closed()
    }

    /**
     * The health of the cluster: down when it is closed or when no topology could ever be read; degraded when the
     * topology leaves slots without a primary; up otherwise.
     *
     * @return the health.
     * @since 1.0.0
     */
    override suspend fun check(): Health {
        val down = DOWN.takeIf { closed.load() } ?: UNREACHABLE.takeIf { discovery.isUnreachable }
        return down ?: DEGRADED.takeIf { discovery.isUncovered } ?: Health.Up
    }

    override fun toString(): String {
        val primaries = discovery.current.primaries
        return "Cluster(${configuration.name}, ${primaries.size} primaries, ${CLOSED.takeIf { isClosed } ?: OPEN})"
    }

    private inline fun <R> admitted(block: () -> Outcome<R, ClientFailure>): Outcome<R, ClientFailure> {
        if (closed.load()) return Outcome.Failure(ClientFailure.Closed)
        calls.update { count -> count + 1 }
        return try {
            block()
        } finally {
            calls.update { count -> count - 1 }
        }
    }

    private suspend fun <R> pinned(
        slot: Int,
        block: suspend (Peer) -> Outcome<R, ClientFailure>,
    ): Outcome<R, ClientFailure> {
        val route = router.routeOf(slot) ?: return Outcome.Failure(Router.UNSERVED)
        return block(peers.at(route.primary)).onFailure(router::observed)
    }

    private companion object {
        private const val CLOSED: String = "closed"
        private const val OPEN: String = "open"
        private val DOWN: Health = Health.down(ReasonCode.Reported)
        private val UNREACHABLE: Health = Health.down(ReasonCode.CheckFailed)
        private val DEGRADED: Health = Health.degraded(ReasonCode.StateMatched)
        private val RETIRE_TIMEOUT: Duration = 5.seconds
    }
}
