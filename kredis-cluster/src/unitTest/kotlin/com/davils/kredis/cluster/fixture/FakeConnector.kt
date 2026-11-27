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

package com.davils.kredis.cluster.fixture

import com.davils.kredis.cluster.internal.Peer
import com.davils.kredis.cluster.internal.PeerConnector
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.redis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.ConcurrentLinkedQueue

internal class FakeConnector(
    val cluster: FakeCluster,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val isTls: Boolean = false,
) : PeerConnector {
    private val created = ConcurrentLinkedQueue<FakePeer>()

    val peers: List<FakePeer> get() = created.toList()

    override fun connect(address: ServerAddress): Peer {
        val client = redis(scope, dispatcher) { tls { isDisabled = true } }
        val peer = FakePeer(address = address, client = client, isTls = isTls, cluster = cluster)
        created += peer
        return peer
    }

    fun at(address: ServerAddress): List<FakePeer> = peers.filter { peer -> peer.address == address }

    fun last(address: ServerAddress): FakePeer = at(address).last()

    fun calls(address: ServerAddress, label: String): Int {
        val commands = at(address).flatMap(FakePeer::commands)
        return commands.count { command -> command == label }
    }
}
