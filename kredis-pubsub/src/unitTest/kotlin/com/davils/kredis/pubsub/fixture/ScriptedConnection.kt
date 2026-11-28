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

package com.davils.kredis.pubsub.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.pubsub.internal.PushConnection
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.io.bytestring.decodeToString
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class ScriptedConnection(override val protocol: Protocol? = Protocol.Resp3) : PushConnection {
    private val inbound = Channel<Reply.Push>(Channel.UNLIMITED)

    private val recorded = ConcurrentLinkedQueue<List<String>>()

    private val closed = AtomicBoolean(false)

    private val broken = AtomicReference<ClientFailure?>(null)

    override val pushes: Flow<Reply.Push> = inbound.receiveAsFlow()

    override val failure: ClientFailure? get() = broken.load()

    val posted: List<List<String>> get() = recorded.toList()

    val isClosed: Boolean get() = closed.load()

    override suspend fun post(command: Command<*>): Outcome<Unit, ClientFailure> {
        recorded += command.words.map { word -> word.decodeToString() }
        return Outcome.Success(Unit)
    }

    override fun close() {
        closed.store(true)
        inbound.close()
    }

    fun send(push: Reply.Push) {
        inbound.trySend(push)
    }

    fun hangUp(failure: ClientFailure? = null) {
        broken.store(failure)
        inbound.close()
    }
}
