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

package com.davils.kredis.cluster.internal

import com.davils.kredis.core.endpoint.ServerAddress
import java.util.concurrent.ConcurrentHashMap

internal class Peers(private val connector: PeerConnector) : AutoCloseable {
    private val open = ConcurrentHashMap<ServerAddress, Peer>()

    fun at(address: ServerAddress): Peer = open.computeIfAbsent(address) { missing -> connector.connect(missing) }

    fun retain(known: Set<ServerAddress>) {
        val stale = open.filterKeys { address -> address !in known }
        stale.forEach { (address, peer) ->
            open.remove(address, peer)
            peer.close()
        }
    }

    fun all(): List<Peer> = open.values.toList()

    override fun close() {
        val all = open.values.toList()
        open.clear()
        all.forEach(Peer::close)
    }
}
