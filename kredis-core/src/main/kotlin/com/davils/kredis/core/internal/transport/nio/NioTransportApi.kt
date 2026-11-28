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

package com.davils.kredis.core.internal.transport.nio

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kore.core.failure.contained
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.transport.TransportApi
import com.davils.kredis.core.internal.transport.TransportOpen
import com.davils.kredis.core.internal.transport.TransportRequest
import com.davils.kredis.core.internal.transport.tls.TlsChannel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.InetSocketAddress

internal class NioTransportApi(private val dispatcher: CoroutineDispatcher) : TransportApi {
    override suspend fun open(request: TransportRequest): TransportOpen {
        val opened = withTimeoutOrNull(request.connectTimeout) { attempt(request) }
        return opened ?: TransportOpen.Failed(ClientFailure.Timeout(request.connectTimeout, Phase.Connect))
    }

    private suspend fun attempt(request: TransportRequest): TransportOpen {
        val addresses = addressesOf(request)
        val share = request.connectTimeout / addresses.size.coerceAtLeast(1)
        var last: TransportOpen = failed(request, UNRESOLVED)
        for (address in addresses) {
            val socketAddress = InetSocketAddress(address, request.address.port.value)
            last = withTimeoutOrNull(share) { connected(request, socketAddress) } ?: failed(request, TIMED_OUT)
            if (last.isFinal()) break
        }
        return last
    }

    private fun TransportOpen.isFinal(): Boolean = this !is TransportOpen.Failed || failure is ClientFailure.Tls

    private suspend fun addressesOf(request: TransportRequest): List<InetAddress> {
        val literals = when (val host = request.address.host) {
            is Host.Literal -> listOf(host.address)
            is Host.Named -> request.resolver.resolve(host)
        }
        return literals.map(::inetOf)
    }

    private fun inetOf(address: IpAddress): InetAddress = InetAddress.getByAddress(address.toByteArray())

    private suspend fun connected(request: TransportRequest, address: InetSocketAddress): TransportOpen {
        val socket = contained {
            SocketIo.open(
                group = request.channelGroup,
                isTcpNoDelay = request.isTcpNoDelay,
                isKeepAlive = request.isKeepAlive,
            )
        }
        return socket.fold(
            onSuccess = { io -> guarded(io) { reached(io, request, address) } },
            onFailure = { thrown -> failed(request, thrown.toString()) },
        )
    }

    private inline fun guarded(io: SocketIo, open: () -> TransportOpen): TransportOpen {
        var opened: TransportOpen? = null
        try {
            opened = open()
            return opened
        } finally {
            if (opened !is TransportOpen.Opened) io.close()
        }
    }

    private suspend fun reached(io: SocketIo, request: TransportRequest, address: InetSocketAddress): TransportOpen =
        when (val outcome = io.connect(address)) {
            is SocketOutcome.Done -> secured(io, request)
            is SocketOutcome.Failed -> refused(io, request, outcome.reason)
        }

    private suspend fun secured(io: SocketIo, request: TransportRequest): TransportOpen {
        val context = request.tls.context ?: return TransportOpen.Opened(PlainChannel(io, BUFFER_SIZE))
        val name = request.tls.serverName ?: request.address.host.toString()
        val engine = contained { context.createEngine(name, request.address.port.value) }
        return engine.fold(
            onSuccess = { created -> handshaken(io, request, TlsChannel(io, created, dispatcher)) },
            onFailure = { thrown -> tlsFailed(io, request, thrown.toString()) },
        )
    }

    private suspend fun handshaken(io: SocketIo, request: TransportRequest, channel: TlsChannel): TransportOpen {
        val refusal = channel.handshake() ?: return TransportOpen.Opened(channel)
        return tlsFailed(io, request, refusal)
    }

    private fun refused(io: SocketIo, request: TransportRequest, reason: String): TransportOpen {
        io.close()
        return failed(request, reason)
    }

    private fun tlsFailed(io: SocketIo, request: TransportRequest, reason: String): TransportOpen {
        io.close()
        return TransportOpen.Failed(ClientFailure.Tls(request.diagnostics.of(reason)))
    }

    private fun failed(request: TransportRequest, reason: String): TransportOpen =
        TransportOpen.Failed(ClientFailure.Connection(Phase.Connect, request.diagnostics.of(reason)))

    private companion object {
        private const val BUFFER_SIZE: Int = 64 * 1_024
        private const val UNRESOLVED: String = "the host could not be resolved"
        private const val TIMED_OUT: String = "an address did not answer in time"
    }
}
