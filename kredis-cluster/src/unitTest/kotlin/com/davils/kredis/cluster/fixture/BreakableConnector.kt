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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.internal.Peer
import com.davils.kredis.cluster.internal.PeerConnector
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure

internal class BreakableConnector(private val fake: FakeConnector) : PeerConnector {
    @Volatile
    var isBroken: Boolean = false

    override fun connect(address: ServerAddress): Peer = Breakable(fake.connect(address))

    private inner class Breakable(private val peer: Peer) : Peer by peer {
        override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
            check(!isBroken || command.name != CLUSTER) { MESSAGE }
            return peer.execute(command)
        }
    }

    companion object {
        const val MESSAGE: String = "a node that throws"
        private const val CLUSTER: String = "CLUSTER"
    }
}
