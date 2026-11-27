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

package com.davils.kredis.cluster.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.core.Limits
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal class Batcher(private val router: Router, private val peers: Peers) {
    suspend fun run(entries: List<Queued<*>>): Outcome<Unit, ClientFailure> {
        if (entries.size > Limits.MAX_PIPELINE_COMMANDS) return refused(entries)
        val targets = targetsOf(entries)
        val groups = targets.groupBy(
            keySelector = { (address, _) -> address },
            valueTransform = { (_, entry) -> entry },
        )
        val sent = coroutineScope {
            val batches = groups.map { (address, group) -> async { peers.at(address).pipeline(group) } }
            batches.awaitAll()
        }
        targets.forEach { (address, entry) -> followed(entry, address) }
        val failure = sent.firstNotNullOfOrNull { result -> result.failureOrNull() }
        return failure?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(Unit)
    }

    private fun refused(entries: List<Queued<*>>): Outcome<Unit, ClientFailure> {
        entries.forEach { entry -> entry.settleFailed(TOO_LARGE) }
        return Outcome.Failure(TOO_LARGE)
    }

    private suspend fun targetsOf(entries: List<Queued<*>>): List<Pair<ServerAddress, Queued<*>>> {
        var anywhere: ServerAddress? = null
        return entries.mapNotNull { entry ->
            val target = when (val placement = Placement.of(entry.command)) {
                Placement.Anywhere -> anywhere ?: router.anyPrimary().also { chosen -> anywhere = chosen }
                is Placement.At -> router.routeOf(placement.slot)?.primary ?: unserved(entry)
                Placement.Spread -> crossSlot(entry)
            }
            target?.let { address -> address to entry }
        }
    }

    private fun unserved(entry: Queued<*>): ServerAddress? {
        entry.settleFailed(Router.UNSERVED)
        return null
    }

    private fun crossSlot(entry: Queued<*>): ServerAddress? {
        router.crossSlot().onFailure(entry::settleFailed)
        return null
    }

    private suspend fun <R> followed(entry: Queued<R>, address: ServerAddress) {
        val failure = entry.result.failureOrNull() ?: return
        if (!Redirect.isRedirect(failure)) return
        entry.settle(router.followed(entry.command, failure, address))
    }

    private companion object {
        private val TOO_LARGE: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.TooLarge)
    }
}
