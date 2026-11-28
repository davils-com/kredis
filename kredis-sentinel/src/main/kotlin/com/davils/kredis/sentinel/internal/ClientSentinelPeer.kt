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

package com.davils.kredis.sentinel.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.pubsub.PubSub
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.io.bytestring.decodeToString

internal class ClientSentinelPeer(
    override val address: ServerAddress,
    private val client: Client,
    private val pubSub: PubSub,
) : SentinelPeer {
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = client.execute(command)

    override fun switches(onRefused: (ClientFailure) -> Unit): Flow<String> {
        val messages = pubSub.subscribe(listOf(SWITCH_MASTER))
        val payloads = messages.map { message -> message.payload.bytes.decodeToString() }
        return payloads.degraded(onRefused)
    }

    override fun close() {
        pubSub.close()
        client.close()
    }

    private companion object {
        private val SWITCH_MASTER: Key = Key.of("+switch-master")
    }
}
