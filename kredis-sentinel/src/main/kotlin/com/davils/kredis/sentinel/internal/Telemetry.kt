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

package com.davils.kredis.sentinel.internal

import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.sentinel.SentinelConfiguration
import com.davils.kredis.sentinel.SentinelEvent

internal class Telemetry(configuration: SentinelConfiguration) {
    private val sentinel: String = configuration.name

    private val reporter = Reporter(
        root = configuration.logger,
        failures = configuration.failures,
        component = COMPONENT,
        name = sentinel,
    )

    private val log = SentinelLog(reporter)

    private val meters: Meters? = configuration.meters?.let(::Meters)

    private val emitter: Emitter<SentinelEvent>? =
        configuration.events?.let { bus -> Emitter(bus, SentinelEvent.TOPIC) }

    fun resolved(peer: DataPeer, isChanged: Boolean) {
        meters?.run { resolutions.with(sentinel, RESOLVED).increment() }
        if (!isChanged) return
        meters?.run { failovers.with(sentinel).increment() }
        val replicas = peer.replicas
        emit { SentinelEvent.Followed(sentinel = sentinel, primary = peer.primary, replicas = replicas.size) }
    }

    fun unresolved(failure: ClientFailure) {
        meters?.run { resolutions.with(sentinel, FAILED).increment() }
        emit { SentinelEvent.Unresolved(sentinel, failure) }
    }

    fun switched() {
        meters?.run { notifications.with(sentinel).increment() }
        emit { SentinelEvent.Switched(sentinel) }
    }

    fun refusedSwitches(address: ServerAddress, failure: ClientFailure) {
        emit { SentinelEvent.SwitchesRefused(sentinel = sentinel, address = address, failure = failure) }
    }

    fun unexpected(loop: String, cause: Throwable) {
        reporter.unexpected(loop, cause)
    }

    suspend fun guarded(loop: String, block: suspend () -> Unit) {
        reporter.guarded(loop, block)
    }

    fun closed() {
        emit { SentinelEvent.Closed(sentinel) }
    }

    private fun emit(event: () -> SentinelEvent) {
        val published = event()
        log.write(published)
        emitter?.emit { published }
    }

    companion object {
        const val DISCOVERY: String = "discovery"
        const val SWITCHES: String = "switches"

        private const val COMPONENT: String = "sentinel"
        private const val RESOLVED: String = "resolved"
        private const val FAILED: String = "failed"
    }
}
