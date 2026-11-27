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

package com.davils.kredis.core.fixture

import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.transport.TransportApi
import com.davils.kredis.core.internal.transport.TransportOpen
import com.davils.kredis.core.internal.transport.TransportRequest
import java.util.concurrent.ConcurrentLinkedQueue

internal class ScriptedTransport(
    private val server: ScriptedServer,
    failures: List<ClientFailure> = emptyList(),
    private val isAnswering: Boolean = true,
    private val unreachable: Set<String> = emptySet(),
) : TransportApi {
    private val pendingFailures = ConcurrentLinkedQueue(failures)

    private val openedChannels = ConcurrentLinkedQueue<ScriptedChannel>()

    private val requested = ConcurrentLinkedQueue<TransportRequest>()

    val channels: List<ScriptedChannel> get() = openedChannels.toList()

    val requests: List<TransportRequest> get() = requested.toList()

    override suspend fun open(request: TransportRequest): TransportOpen {
        requested += request
        val failure = refusalOf(request) ?: pendingFailures.poll()
        if (failure != null) return TransportOpen.Failed(failure)
        val channel = ScriptedChannel(server, isAnswering)
        openedChannels += channel
        return TransportOpen.Opened(channel)
    }

    private fun refusalOf(request: TransportRequest): ClientFailure? {
        val isUnreachable = request.address.toString() in unreachable
        return ClientFailure.Connection(Phase.Connect).takeIf { isUnreachable }
    }
}
