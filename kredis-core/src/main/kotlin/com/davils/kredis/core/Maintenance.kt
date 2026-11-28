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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal class Maintenance(
    private val scope: CoroutineScope,
    private val configuration: ClientConfiguration,
    private val pool: ConnectionPool,
    private val router: Router,
    private val connections: () -> List<Connection>,
    private val reauthenticate: suspend () -> Unit,
) {
    fun start() {
        Ticker.start(scope, configuration.pool.evictionInterval) { pool.maintain() }
        val heartbeat = configuration.connection.heartbeat
        if (heartbeat.isEnabled) {
            Ticker.start(scope, heartbeat.interval) { beat() }
            if (router.replicas.isNotEmpty()) Ticker.start(scope, heartbeat.interval) { router.probe() }
        }
        val interval = configuration.reauthentication ?: return
        Ticker.start(scope, interval) { reauthenticate() }
    }

    private suspend fun beat() = coroutineScope {
        val heartbeat = configuration.connection.heartbeat
        connections().forEach { connection -> launch { connection.beat(heartbeat) } }
        launch { pool.maintained { connection -> connection.beat(heartbeat) } }
    }
}
