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

package com.davils.kredis.core.internal.connection

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.resilience.Guard
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.transport.TransportApi
import com.davils.kredis.core.internal.transport.TransportOpen
import com.davils.kredis.core.internal.transport.TransportRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
internal class ConnectionFactory(
    private val configuration: ClientConfiguration,
    address: ServerAddress,
    private val transport: TransportApi,
    private val scope: CoroutineScope,
    private val guard: Guard,
    private val wiring: ConnectionWiring,
) {
    private val diagnostics = Diagnostics(configuration.telemetry.isDiagnosticsEnabled)

    private val handshake = Handshake(configuration, diagnostics)

    private val timeSource = configuration.telemetry.timeSource

    val node: String = address.toString()

    private val request = TransportRequest(
        address = address,
        tls = configuration.tls,
        connectTimeout = configuration.connection.connectTimeout,
        isTcpNoDelay = configuration.connection.isTcpNoDelay,
        isKeepAlive = configuration.connection.isKeepAlive,
        resolver = wiring.resolver,
        channelGroup = configuration.connection.channelGroup,
        diagnostics = diagnostics,
    )

    suspend fun open(isTracked: Boolean = false, isListened: Boolean = isTracked): Outcome<Connection, ClientFailure> =
        guard.connect {
            val started = timeSource.markNow()
            val result = attempt(isTracked, isListened)
            when (result) {
                is Outcome.Success -> {
                    wiring.observer.opened(
                        node = node,
                        connection = result.value.id,
                        info = checkNotNull(result.value.info),
                        duration = started.elapsedNow(),
                    )
                }

                is Outcome.Failure -> {
                    wiring.observer.failed(node, result.failure, started.elapsedNow())
                }
            }
            result
        }

    suspend fun reauthenticate(connection: Connection): Boolean {
        val failure = handshake.reauthenticate(connection) ?: return true
        wiring.observer.reauthenticationFailed(node = connection.node, connection = connection.id, failure = failure)
        return false
    }

    private suspend fun attempt(isTracked: Boolean, isListened: Boolean): Outcome<Connection, ClientFailure> {
        val channel = when (val opened = transport.open(request)) {
            is TransportOpen.Opened -> opened.channel
            is TransportOpen.Failed -> return Outcome.Failure(opened.failure)
        }
        val connection = Connection(
            id = wiring.ids.incrementAndFetch(),
            node = node,
            channel = channel,
            settings = ConnectionSettings.of(configuration, isListened),
            timeSource = timeSource,
            listener = wiring.listener,
            diagnostics = diagnostics,
        )
        connection.start(scope)
        return when (val greeted = greeted(connection, isTracked)) {
            is HandshakeResult.Ready -> ready(connection, greeted)
            is HandshakeResult.Failed -> Outcome.Failure(greeted.failure)
        }
    }

    private suspend fun greeted(connection: Connection, isTracked: Boolean): HandshakeResult {
        val timeout = configuration.connection.connectTimeout
        var greeted: HandshakeResult? = null
        try {
            greeted = withTimeoutOrNull(timeout) { handshake.perform(connection, isTracked) }
                ?: HandshakeResult.Failed(ClientFailure.Timeout(timeout, Phase.Handshake))
            return greeted
        } finally {
            if (greeted !is HandshakeResult.Ready) connection.close()
        }
    }

    private fun ready(connection: Connection, ready: HandshakeResult.Ready): Outcome<Connection, ClientFailure> {
        connection.negotiate(ready.info)
        return Outcome.Success(connection)
    }
}
