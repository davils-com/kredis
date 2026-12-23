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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.cluster.internal

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.onFailure
import com.davils.kore.core.outcome.onSuccess
import com.davils.kredis.cluster.ClusterConfiguration
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Shard
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class Discovery(
    private val configuration: ClusterConfiguration,
    private val peers: Peers,
    private val telemetry: Telemetry,
    private val scope: CoroutineScope,
) {
    private val table = MutableStateFlow(SlotTable.EMPTY)

    private val mutableTopology = MutableStateFlow(Topology.EMPTY)

    private val known = AtomicReference(configuration.seeds.toSet())

    private val announced = AtomicReference<Map<ServerAddress, ServerAddress>>(emptyMap())

    private val guard = Mutex()

    private val generation = AtomicLong(0)

    private val refreshing = AtomicBoolean(false)

    private val failed = AtomicBoolean(false)

    private val cooling = AtomicBoolean(false)

    private val pending = AtomicBoolean(false)

    val topology: StateFlow<Topology> = mutableTopology.asStateFlow()

    val current: SlotTable get() = table.value

    val isUnreachable: Boolean get() = current.isEmpty && failed.load()

    val isUncovered: Boolean
        get() {
            val routes = current
            return !routes.isEmpty && !routes.isComplete
        }

    suspend fun refresh(): Outcome<Topology, ClientFailure> = guard.withLock { refreshed() }

    suspend fun ensured(): SlotTable {
        if (current.isEmpty) refreshOnce()
        return current
    }

    fun requestRefresh() {
        pending.store(true)
        if (cooling.load() || !refreshing.compareAndSet(expectedValue = false, newValue = true)) return
        scope.launch { telemetry.guarded(Telemetry.DISCOVERY) { requested() } }
    }

    fun moved(slot: Int, owner: ServerAddress) {
        table.update { routes -> routes.moved(slot, owner) }
        telemetry.moved(slot, owner)
        requestRefresh()
    }

    fun announcedOf(address: ServerAddress): ServerAddress = announced.load()[address] ?: address

    suspend fun admitted(target: ServerAddress): ServerAddress? {
        val mapped = mapped(target)
        if (isAdmitted(target, mapped)) return mapped
        refreshOnce()
        return mapped.takeIf { isAdmitted(target, mapped) }
    }

    private fun isAdmitted(target: ServerAddress, mapped: ServerAddress): Boolean =
        mapped != target || mapped in known.load()

    private suspend fun requested() {
        try {
            pending.store(false)
            refresh()
        } finally {
            refreshing.store(false)
        }
    }

    private suspend fun refreshOnce() {
        val seen = generation.load()
        guard.withLock {
            val isFresh = generation.load() != seen || cooling.load()
            if (!isFresh) refreshed()
        }
    }

    private suspend fun refreshed(): Outcome<Topology, ClientFailure> {
        val timeout = configuration.refreshTimeout
        val discovered = withTimeoutOrNull(timeout) { discovered() } ?: Outcome.Failure(timedOut(timeout))
        val current = generation.incrementAndFetch()
        cooled(current)
        return discovered.onSuccess(::applied).onFailure(::unapplied)
    }

    private fun cooled(current: Long) {
        cooling.store(true)
        scope.launch {
            delay(configuration.minRefreshInterval)
            uncooled(current)
        }
    }

    private fun uncooled(current: Long) {
        if (generation.load() != current) return
        cooling.store(false)
        if (pending.load()) requestRefresh()
    }

    private suspend fun discovered(): Outcome<Topology, ClientFailure> {
        var last: Outcome<Topology, ClientFailure> = Outcome.Failure(ClientFailure.Closed)
        for (address in candidates()) {
            val peer = peers.at(address)
            last = peer.execute(ShardsDecoder.command(peer.isTls))
            if (last is Outcome.Success) return last.map(::mapped)
        }
        return last
    }

    private fun candidates(): List<ServerAddress> {
        val primaries = current.primaries
        val nodes = topology.value.nodes.map(Node::address)
        return (primaries.take(1) + configuration.seeds + primaries + nodes).distinct()
    }

    private fun timedOut(timeout: Duration): ClientFailure = ClientFailure.Timeout(limit = timeout, phase = Phase.Reply)

    private fun mapped(topology: Topology): Topology = Topology(
        topology.shards.map { shard ->
            Shard(slots = shard.slots, primary = mapped(shard.primary), replicas = shard.replicas.map(::mapped))
        },
    )

    private fun mapped(node: Node): Node = Node(
        id = node.id,
        address = mapped(node.announced),
        announced = node.announced,
        isPrimary = node.isPrimary,
        isHealthy = node.isHealthy,
    )

    private fun mapped(address: ServerAddress): ServerAddress {
        val map = configuration.addressMap
        val mapped = isolated { map.map(address) }.onFailure(::unexpected)
        return mapped.getOrNull() ?: address
    }

    private fun unexpected(cause: Throwable) {
        telemetry.unexpected(Telemetry.DISCOVERY, cause)
    }

    private fun applied(topology: Topology) {
        val nodes = topology.nodes
        table.value = SlotTable.of(topology)
        mutableTopology.value = topology
        known.store(nodes.map(Node::address).toSet() + configuration.seeds)
        announced.store(nodes.associate { node -> node.address to node.announced })
        failed.store(false)
        peers.retain(known.load())
        telemetry.refreshed(topology)
    }

    private fun unapplied(failure: ClientFailure) {
        failed.store(true)
        telemetry.refreshFailed(failure)
    }
}
