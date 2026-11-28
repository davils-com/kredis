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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.cluster.internal

import com.davils.kredis.core.endpoint.ServerAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal class Peers(
    private val connector: PeerConnector,
    private val scope: CoroutineScope,
    private val retireTimeout: Duration,
) : AutoCloseable {
    private val open = ConcurrentHashMap<ServerAddress, Peer>()

    private val retiring = ConcurrentHashMap.newKeySet<Peer>()

    private val closed = AtomicBoolean(false)

    fun at(address: ServerAddress): Peer {
        val peer = open.computeIfAbsent(address) { missing -> connector.connect(missing) }
        if (closed.load()) closedLate(address, peer)
        return peer
    }

    fun retain(known: Set<ServerAddress>) {
        val stale = open.filterKeys { address -> address !in known }
        stale.forEach { (address, peer) -> if (open.remove(address, peer)) retired(peer) }
    }

    fun all(): List<Peer> = open.values.toList()

    override fun close() {
        closed.store(true)
        val all = open.values.toList() + retiring.toList()
        open.clear()
        retiring.clear()
        all.forEach(Peer::close)
    }

    private fun closedLate(address: ServerAddress, peer: Peer) {
        open.remove(address, peer)
        peer.close()
    }

    private fun retired(peer: Peer) {
        retiring += peer
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                peer.drain(retireTimeout)
            } finally {
                retiring -= peer
                peer.close()
            }
        }
    }
}
