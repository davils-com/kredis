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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.sentinel.internal.PeerConnector
import com.davils.kredis.sentinel.internal.SentinelPeer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal class BreakableConnector(private val fake: FakeConnector, private val isSwitching: Boolean = true) :
    PeerConnector by fake {
    @Volatile
    var isBroken: Boolean = false

    override fun sentinel(address: ServerAddress): SentinelPeer = Breakable(fake.sentinel(address))

    private inner class Breakable(private val peer: SentinelPeer) : SentinelPeer by peer {
        override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
            check(!isBroken) { MESSAGE }
            return peer.execute(command)
        }

        override fun switches(onRefused: (ClientFailure) -> Unit): Flow<String> {
            val broken = flow<String> { error(MESSAGE) }
            return peer.switches(onRefused).takeIf { isSwitching } ?: broken
        }
    }

    companion object {
        const val MESSAGE: String = "a sentinel that throws"
    }
}
