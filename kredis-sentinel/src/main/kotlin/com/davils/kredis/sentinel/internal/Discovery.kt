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

package com.davils.kredis.sentinel.internal

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.onFailure
import com.davils.kore.core.outcome.onSuccess
import com.davils.kredis.core.Limits
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.SentinelBuilder
import com.davils.kredis.sentinel.SentinelConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class Discovery(
    private val configuration: SentinelConfiguration,
    private val connector: PeerConnector,
    private val telemetry: Telemetry,
    private val scope: CoroutineScope,
) {
    private val known = AtomicReference(configuration.sentinels)

    private val sentinels = ConcurrentHashMap<ServerAddress, SentinelPeer>()

    private val current = AtomicReference<DataPeer?>(null)

    private val mutablePrimary = MutableStateFlow<ServerAddress?>(null)

    private val guard = Mutex()

    private val refreshing = AtomicBoolean(false)

    private val failed = AtomicBoolean(false)

    private val closed = AtomicBoolean(false)

    private val answered = AtomicReference<Set<ServerAddress>>(emptySet())

    private val prefix: String = "${configuration.master} "

    val primary: StateFlow<ServerAddress?> = mutablePrimary.asStateFlow()

    val followed: DataPeer? get() = current.load()

    val hasFailed: Boolean get() = failed.load()

    val sentinelCount: Int get() = known.load().size

    init {
        configuration.sentinels.forEach(::sentinelAt)
    }

    suspend fun peer(): Outcome<DataPeer, ClientFailure> {
        val found = current.load() ?: return resolve()
        return Outcome.Success(found)
    }

    suspend fun resolve(): Outcome<DataPeer, ClientFailure> = guard.withLock {
        val located = located().onSuccess(::adopted)
        located.onFailure(::unresolved)
    }

    fun requestRefresh() {
        if (!refreshing.compareAndSet(expectedValue = false, newValue = true)) return
        scope.launch { telemetry.guarded(Telemetry.DISCOVERY) { requested() } }
    }

    fun close() {
        closed.store(true)
        sentinels.values.forEach(SentinelPeer::close)
        sentinels.clear()
        current.exchange(null)?.close()
    }

    private suspend fun requested() {
        try {
            resolve()
        } finally {
            refreshing.store(false)
        }
    }

    private suspend fun located(): Outcome<DataPeer, ClientFailure> {
        var last: Outcome<DataPeer, ClientFailure> = Outcome.Failure(UNRESOLVED)
        for (address in known.load()) {
            last = askedAt(sentinelAt(address))
            if (last is Outcome.Success) return last
        }
        return last
    }

    private suspend fun askedAt(sentinel: SentinelPeer): Outcome<DataPeer, ClientFailure> {
        val announced = sentinel.execute(SentinelCommands.primaryOf(configuration.master))
        return announced.flatMap { address -> verifiedOrUnknown(sentinel, address) }
    }

    private suspend fun verifiedOrUnknown(
        sentinel: SentinelPeer,
        address: ServerAddress?,
    ): Outcome<DataPeer, ClientFailure> {
        val accepted = address?.takeIf(::isAccepted) ?: return Outcome.Failure(UNRESOLVED)
        val primary = mapped(accepted)
        val verified = verified(primary = primary, replicas = replicasOf(sentinel, primary))
        if (verified is Outcome.Success) learned(sentinel)
        return verified
    }

    private suspend fun verified(
        primary: ServerAddress,
        replicas: List<ServerAddress>,
    ): Outcome<DataPeer, ClientFailure> {
        val existing = current.load()?.takeIf { peer -> isFollowing(peer, primary, replicas) }
        val peer = existing ?: built(primary, replicasConfirmed(replicas)) ?: return Outcome.Failure(UNRESOLVED)
        val role = peer.execute(SentinelCommands.role)
        val isPrimary = role.getOrNull() == SentinelCommands.PRIMARY
        if (isPrimary && peer !== existing) answered.store(replicas.toSet())
        if (!isPrimary && peer !== existing) peer.close()
        return Outcome.Success(peer).takeIf { isPrimary } ?: Outcome.Failure(role.failureOrNull() ?: UNRESOLVED)
    }

    private fun isFollowing(peer: DataPeer, primary: ServerAddress, replicas: List<ServerAddress>): Boolean {
        val listed = replicas.toSet()
        val isListed = peer.replicas.toSet() == listed || answered.load() == listed
        return peer.primary == primary && isListed
    }

    private fun built(primary: ServerAddress, replicas: List<ServerAddress>): DataPeer? {
        val connected = isolated { connector.data(primary, replicas) }.onFailure(::unexpected)
        return connected.getOrNull()
    }

    private suspend fun replicasConfirmed(replicas: List<ServerAddress>): List<ServerAddress> =
        replicas.filter { replica -> isReplica(replica) }

    private suspend fun isReplica(address: ServerAddress): Boolean {
        val probed = isolated { connector.probe(address) }.onFailure(::unexpected)
        val probe = probed.getOrNull() ?: return false
        val role = probe.execute(SentinelCommands.role).getOrNull()
        probe.close()
        return role in SentinelCommands.REPLICAS
    }

    private fun isAccepted(address: ServerAddress): Boolean {
        val accepts = configuration.acceptance
        val accepted = isolated { accepts(address) }.onFailure(::unexpected)
        return accepted.getOrNull() == true
    }

    private suspend fun replicasOf(sentinel: SentinelPeer, primary: ServerAddress): List<ServerAddress> {
        if (configuration.readFrom == ReadFrom.Primary) return emptyList()
        val listed = sentinel.execute(SentinelCommands.replicasOf(configuration.master))
        val answered = listed.getOrNull().orEmpty()
        val replicas = answered.filter(::isAccepted)
        val distinct = replicas.map(::mapped).distinct()
        val others = distinct.filterNot { replica -> replica == primary }
        return others.take(Limits.MAX_REPLICAS)
    }

    private suspend fun learned(sentinel: SentinelPeer) {
        val answered = sentinel.execute(SentinelCommands.peersOf(configuration.master))
        val listed = answered.getOrNull().orEmpty()
        val peers = listed.filter(::isAccepted).map(::mapped)
        val all = (configuration.sentinels + sentinel.address + peers).distinct()
        val kept = all.take(SentinelBuilder.MAX_SENTINELS)
        known.store(kept)
        val dropped = sentinels.filterKeys { address -> address !in kept }
        dropped.forEach { (address, peer) ->
            sentinels.remove(address, peer)
            peer.close()
        }
        kept.forEach(::sentinelAt)
    }

    private fun adopted(peer: DataPeer) {
        val previous = current.exchange(peer)
        val isChanged = previous !== peer
        if (closed.load()) return abandoned(peer, previous)
        failed.store(false)
        mutablePrimary.value = peer.primary
        telemetry.resolved(peer, isChanged)
        if (previous != null && isChanged) scope.launch(start = CoroutineStart.UNDISPATCHED) { previous.retire() }
    }

    private fun abandoned(peer: DataPeer, previous: DataPeer?) {
        val _ = current.compareAndExchange(expectedValue = peer, newValue = null)
        listOfNotNull(peer, previous).forEach(DataPeer::close)
    }

    private fun unexpected(cause: Throwable) {
        telemetry.unexpected(Telemetry.DISCOVERY, cause)
    }

    private fun unresolved(failure: ClientFailure) {
        failed.store(true)
        telemetry.unresolved(failure)
    }

    private fun sentinelAt(address: ServerAddress): SentinelPeer {
        val peer = sentinels.computeIfAbsent(address) { missing ->
            val built = connector.sentinel(missing)
            scope.launch { telemetry.guarded(Telemetry.SWITCHES) { watched(built) } }
            built
        }
        if (closed.load()) closedLate(address, peer)
        return peer
    }

    private fun closedLate(address: ServerAddress, peer: SentinelPeer) {
        sentinels.remove(address, peer)
        peer.close()
    }

    private suspend fun watched(peer: SentinelPeer) {
        val announced = peer.switches { failure -> telemetry.refusedSwitches(peer.address, failure) }
        val switches = announced.filter { payload -> payload.startsWith(prefix) }
        switches.collect {
            telemetry.switched()
            requestRefresh()
        }
    }

    private fun mapped(address: ServerAddress): ServerAddress {
        val map = configuration.addressMap
        val mapped = isolated { map.map(address) }.onFailure(::unexpected)
        return mapped.getOrNull() ?: address
    }

    companion object {
        val UNRESOLVED: ClientFailure = ClientFailure.Unavailable(UnavailableReason.NoPrimary)
    }
}
