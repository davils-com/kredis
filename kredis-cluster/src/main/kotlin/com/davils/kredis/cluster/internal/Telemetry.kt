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

import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.cluster.ClusterConfiguration
import com.davils.kredis.cluster.ClusterEvent
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure

internal class Telemetry(configuration: ClusterConfiguration) {
    private val cluster: String = configuration.name

    private val reporter = Reporter(
        root = configuration.logger,
        failures = configuration.failures,
        component = COMPONENT,
        name = cluster,
    )

    private val log = ClusterLog(reporter)

    private val meters: Meters? = configuration.meters?.let(::Meters)

    private val emitter: Emitter<ClusterEvent>? =
        configuration.events?.let { bus -> Emitter(bus, ClusterEvent.TOPIC) }

    fun refreshed(topology: Topology) {
        meters?.run { refreshes.with(cluster, REFRESHED).increment() }
        val nodes = topology.nodes
        emit { ClusterEvent.Refreshed(cluster = cluster, shards = topology.shards.size, nodes = nodes.size) }
    }

    fun refreshFailed(failure: ClientFailure) {
        meters?.run { refreshes.with(cluster, FAILED).increment() }
        emit { ClusterEvent.RefreshFailed(cluster, failure) }
    }

    fun moved(slot: Int, node: ServerAddress) {
        redirected(MOVED)
        emit { ClusterEvent.Moved(cluster = cluster, slot = slot, node = node) }
    }

    fun asked() {
        redirected(ASK)
    }

    fun refused(slot: Int) {
        redirected(REFUSED)
        emit { ClusterEvent.RedirectRefused(cluster, slot) }
    }

    fun exhausted(slot: Int) {
        redirected(EXHAUSTED)
        emit { ClusterEvent.RedirectsExhausted(cluster, slot) }
    }

    fun crossSlot() {
        meters?.run { crossSlot.with(cluster).increment() }
    }

    fun replicaRead(isReplica: Boolean) {
        val target = REPLICA.takeIf { isReplica } ?: PRIMARY
        meters?.run { replicaReads.with(cluster, target).increment() }
    }

    fun unexpected(loop: String, cause: Throwable) {
        reporter.unexpected(loop, cause)
    }

    suspend fun guarded(loop: String, block: suspend () -> Unit) {
        reporter.guarded(loop, block)
    }

    fun closed() {
        emit { ClusterEvent.Closed(cluster) }
    }

    private fun redirected(kind: String) {
        meters?.run { redirects.with(cluster, kind).increment() }
    }

    private fun emit(event: () -> ClusterEvent) {
        val published = event()
        log.write(published)
        emitter?.emit { published }
    }

    companion object {
        const val DISCOVERY: String = "discovery"

        private const val COMPONENT: String = "cluster"
        private const val REFRESHED: String = "refreshed"
        private const val FAILED: String = "failed"
        private const val MOVED: String = "moved"
        private const val ASK: String = "ask"
        private const val REFUSED: String = "refused"
        private const val EXHAUSTED: String = "exhausted"
        private const val REPLICA: String = "replica"
        private const val PRIMARY: String = "primary"
    }
}
