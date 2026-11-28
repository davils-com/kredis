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

package com.davils.kredis.sentinel.fixture

import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.redis
import com.davils.kredis.sentinel.internal.DataPeer
import com.davils.kredis.sentinel.internal.PeerConnector
import com.davils.kredis.sentinel.internal.SentinelPeer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.ConcurrentLinkedQueue

internal class FakeConnector(
    val world: FakeWorld,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) : PeerConnector {
    private val createdSentinels = ConcurrentLinkedQueue<FakeSentinelPeer>()

    private val createdData = ConcurrentLinkedQueue<FakeDataPeer>()

    private val createdProbes = ConcurrentLinkedQueue<FakeDataPeer>()

    val probes: List<FakeDataPeer> get() = createdProbes.toList()

    val sentinels: List<FakeSentinelPeer> get() = createdSentinels.toList()

    val data: List<FakeDataPeer> get() = createdData.toList()

    override fun sentinel(address: ServerAddress): SentinelPeer {
        val peer = FakeSentinelPeer(address, world)
        createdSentinels += peer
        return peer
    }

    override fun data(primary: ServerAddress, replicas: List<ServerAddress>): DataPeer {
        val client = redis(scope, dispatcher) { tls { isDisabled = true } }
        val peer = FakeDataPeer(primary = primary, replicas = replicas, client = client, world = world)
        createdData += peer
        return peer
    }

    override fun probe(address: ServerAddress): DataPeer {
        val client = redis(scope, dispatcher) { tls { isDisabled = true } }
        val peer = FakeDataPeer(primary = address, replicas = emptyList(), client = client, world = world)
        createdProbes += peer
        return peer
    }
}
