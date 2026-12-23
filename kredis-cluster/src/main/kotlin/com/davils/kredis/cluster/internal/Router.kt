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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.cluster.ClusterConfiguration
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.replica.ReadFrom
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement

internal class Router(
    configuration: ClusterConfiguration,
    private val peers: Peers,
    private val discovery: Discovery,
    private val telemetry: Telemetry,
) {
    private val maxRedirects: Int = configuration.maxRedirects

    private val readFrom: ReadFrom = configuration.readFrom

    private val seeds: List<ServerAddress> = configuration.seeds

    private val primaryCursor = AtomicInt(0)

    private val replicaCursor = AtomicInt(0)

    suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        val placement = Placement.of(command)
        return placed(command, placement)
    }

    private suspend fun <R> placed(command: Command<R>, placement: Placement): Outcome<R, ClientFailure> =
        when (placement) {
            Placement.Anywhere -> {
                routed(command = command, address = anyPrimary(), isAsk = false, remaining = maxRedirects)
            }

            is Placement.At -> {
                at(command, placement.slot)
            }

            Placement.Spread -> {
                crossSlot()
            }
        }

    suspend fun <R> blocked(command: BlockingCommand<R>): Outcome<R, ClientFailure> =
        when (val placement = Placement.of(command.command)) {
            Placement.Anywhere -> blockedOn(anyPrimary(), command)
            is Placement.At -> blockedIn(placement.slot, command)
            Placement.Spread -> crossSlot()
        }

    private suspend fun <R> blockedIn(slot: Int, command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val route = routeOf(slot) ?: return Outcome.Failure(UNSERVED)
        return blockedOn(route.primary, command)
    }

    private suspend fun <R> blockedOn(address: ServerAddress, command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val leased = peers.at(address).exclusive { scope -> scope.block(command) }
        return leased.flatMap { result -> result }.onFailure(::observed)
    }

    fun crossSlot(): Outcome<Nothing, ClientFailure> {
        telemetry.crossSlot()
        return Outcome.Failure(Pinning.crossSlot)
    }

    suspend fun anyPrimary(): ServerAddress {
        val primaries = discovery.ensured().primaries.ifEmpty { seeds }
        return primaries[indexOf(primaryCursor, primaries.size)]
    }

    suspend fun routeOf(slot: Int): Route? {
        val route = discovery.ensured().routeOf(slot)
        if (route == null) discovery.requestRefresh()
        return route
    }

    suspend fun <R> followed(
        command: Command<R>,
        failure: ClientFailure,
        asked: ServerAddress,
    ): Outcome<R, ClientFailure> {
        val redirect = Redirect.of(failure, discovery.announcedOf(asked)) ?: return Outcome.Failure(failure)
        return redirected(command, redirect, maxRedirects)
    }

    fun observed(failure: ClientFailure) {
        val isMoved = (failure as? ClientFailure.Server)?.code == ErrorCode.Moved
        if (isMoved || failure is ClientFailure.Connection) discovery.requestRefresh()
    }

    private suspend fun <R> at(command: Command<R>, slot: Int): Outcome<R, ClientFailure> {
        val route = routeOf(slot) ?: return Outcome.Failure(UNSERVED)
        return served(command, route)
    }

    private suspend fun <R> served(command: Command<R>, route: Route): Outcome<R, ClientFailure> {
        val isReplicaRead = readFrom != ReadFrom.Primary && command.safety == Safety.ReadOnly
        if (isReplicaRead && Shareability.isShareable(command)) return replicaRead(command, route)
        return routed(command = command, address = route.primary, isAsk = false, remaining = maxRedirects)
    }

    private suspend fun <R> replicaRead(command: Command<R>, route: Route): Outcome<R, ClientFailure> {
        val replica = replicaOf(route) ?: return withoutReplica(command, route)
        val peer = peers.at(replica)
        return when (val result = peer.read(command)) {
            is Outcome.Success -> {
                result.also { telemetry.replicaRead(isReplica = true) }
            }

            is Outcome.Failure -> {
                replicaFailed(command = command, route = route, replica = replica, failure = result.failure)
            }
        }
    }

    private suspend fun <R> replicaFailed(
        command: Command<R>,
        route: Route,
        replica: ServerAddress,
        failure: ClientFailure,
    ): Outcome<R, ClientFailure> {
        val redirect = Redirect.of(failure, discovery.announcedOf(replica))
        if (redirect != null) return redirected(command, redirect, maxRedirects)
        return unredirected(command, route, failure)
    }

    private suspend fun <R> unredirected(
        command: Command<R>,
        route: Route,
        failure: ClientFailure,
    ): Outcome<R, ClientFailure> {
        val isFinal = failure is ClientFailure.Server || readFrom == ReadFrom.Replica
        if (isFinal) return Outcome.Failure(failure)
        return onPrimary(command, route)
    }

    private suspend fun <R> withoutReplica(command: Command<R>, route: Route): Outcome<R, ClientFailure> {
        if (readFrom == ReadFrom.Replica) return Outcome.Failure(NO_REPLICA)
        return onPrimary(command, route)
    }

    private suspend fun <R> onPrimary(command: Command<R>, route: Route): Outcome<R, ClientFailure> {
        telemetry.replicaRead(isReplica = false)
        return routed(command = command, address = route.primary, isAsk = false, remaining = maxRedirects)
    }

    private fun replicaOf(route: Route): ServerAddress? {
        val replicas = route.replicas
        if (replicas.isEmpty()) return null
        return replicas[indexOf(replicaCursor, replicas.size)]
    }

    private suspend fun <R> routed(
        command: Command<R>,
        address: ServerAddress,
        isAsk: Boolean,
        remaining: Int,
    ): Outcome<R, ClientFailure> {
        val result = sent(peers.at(address), command, isAsk).onFailure(::observed)
        val failure = result.failureOrNull()
        val redirect = failure?.let { found -> Redirect.of(found, discovery.announcedOf(address)) } ?: return result
        return redirected(command, redirect, remaining)
    }

    private suspend fun <R> sent(peer: Peer, command: Command<R>, isAsk: Boolean): Outcome<R, ClientFailure> {
        if (isAsk) return peer.asking(command)
        return peer.execute(command)
    }

    private suspend fun <R> redirected(
        command: Command<R>,
        redirect: Redirect,
        remaining: Int,
    ): Outcome<R, ClientFailure> {
        if (remaining <= 0) return exhausted(redirect)
        return hopped(command, redirect, remaining)
    }

    private suspend fun <R> hopped(command: Command<R>, redirect: Redirect, remaining: Int): Outcome<R, ClientFailure> {
        val target = discovery.admitted(redirect.target) ?: return refused(redirect)
        if (redirect.isAsk) telemetry.asked()
        if (!redirect.isAsk) discovery.moved(redirect.slot, target)
        return routed(command = command, address = target, isAsk = redirect.isAsk, remaining = remaining - 1)
    }

    private fun exhausted(redirect: Redirect): Outcome<Nothing, ClientFailure> {
        telemetry.exhausted(redirect.slot)
        return Outcome.Failure(redirect.failure)
    }

    private fun refused(redirect: Redirect): Outcome<Nothing, ClientFailure> {
        telemetry.refused(redirect.slot)
        return Outcome.Failure(redirect.failure)
    }

    private fun indexOf(cursor: AtomicInt, size: Int): Int = (cursor.fetchAndIncrement() and Int.MAX_VALUE) % size

    companion object {
        val UNSERVED: ClientFailure = ClientFailure.Unavailable(UnavailableReason.SlotUnserved)

        private val NO_REPLICA: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.NoReplica)
    }
}
