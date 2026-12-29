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

package com.davils.kredis.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.pool.ConnectionPool
import com.davils.kredis.core.internal.replica.Router
import com.davils.kredis.core.internal.telemetry.ConnectionGauges
import com.davils.kredis.core.internal.telemetry.Telemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class Maintenance(
    private val scope: CoroutineScope,
    private val configuration: ClientConfiguration,
    private val pool: ConnectionPool,
    private val router: Router,
    private val telemetry: Telemetry,
    private val connections: () -> List<Connection>,
    private val gauges: ConnectionGauges,
    private val reauthenticate: suspend () -> Unit,
) {
    fun start() {
        telemetry.gauges(gauges)
        if (telemetry.isMetered) tick(GAUGES, SAMPLING) { telemetry.gauges(gauges) }
        tick(EVICTION, configuration.pool.evictionInterval) { pool.maintain() }
        val heartbeat = configuration.connection.heartbeat
        if (heartbeat.isEnabled) {
            tick(HEARTBEAT, heartbeat.interval) { beat() }
            if (router.replicas.isNotEmpty()) tick(REPLICAS, heartbeat.interval) { router.probe() }
        }
        val interval = configuration.reauthentication ?: return
        tick(REAUTHENTICATION, interval) { reauthenticate() }
    }

    private fun tick(loop: String, interval: Duration, action: suspend () -> Unit) {
        Ticker.start(
            scope = scope,
            interval = interval,
            onFailure = { cause -> telemetry.unexpected(loop, cause) },
            action = action,
        )
    }

    private suspend fun beat() = coroutineScope {
        val heartbeat = configuration.connection.heartbeat
        connections().forEach { connection -> launch { connection.beat(heartbeat) } }
        launch { pool.maintained { connection -> connection.beat(heartbeat) } }
    }

    private companion object {
        private const val GAUGES: String = "gauges"
        private val SAMPLING: Duration = 5.seconds
        private const val EVICTION: String = "eviction"
        private const val HEARTBEAT: String = "heartbeat"
        private const val REPLICAS: String = "replicas"
        private const val REAUTHENTICATION: String = "reauthentication"
    }
}
