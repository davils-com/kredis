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

import com.davils.kredis.core.internal.protocol.RespEncoder
import com.davils.kredis.core.internal.protocol.RespRead
import com.davils.kredis.core.internal.protocol.RespReader
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import kotlinx.coroutines.channels.Channel
import kotlinx.io.Buffer
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.readByteArray
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class ScriptedChannel(
    private val server: ScriptedServer,
    private val isAnswering: Boolean = true,
    private val gate: Channel<Unit>? = null,
) : TransportChannel {
    private val inbound = Channel<ByteArray>(Channel.UNLIMITED)

    private val closed = AtomicBoolean(false)

    private val written = ConcurrentLinkedQueue<Int>()

    val isClosed: Boolean get() = closed.load()

    val writes: List<Int> get() = written.toList()

    override suspend fun read(buffer: Buffer): TransportRead {
        val bytes = inbound.receiveCatching().getOrNull() ?: return TransportRead.Ended(HUNG_UP)
        buffer.write(bytes)
        return TransportRead.Read(bytes.size)
    }

    override suspend fun write(buffer: Buffer): TransportWrite {
        gate?.receive()
        val commands = commandsOf(buffer)
        written += commands.size
        val isRefused = server.isWriteFailing || commands.any(server::isRefused)
        if (isRefused) return TransportWrite.Failed(REFUSED)
        commands.forEach { command -> answer(command) }
        return TransportWrite.Written
    }

    override fun close() {
        closed.store(true)
        inbound.close()
    }

    fun send(reply: Reply) {
        val sink = Buffer()
        RespEncoder.encode(reply, sink)
        inbound.trySend(sink.readByteArray())
    }

    fun sendRaw(text: String) {
        inbound.trySend(text.encodeToByteArray())
    }

    fun hangUp() {
        inbound.close()
    }

    private fun answer(command: List<String>) {
        val replies = server.answer(command)
        if (!isAnswering) return
        replies.forEach(::send)
    }

    private suspend fun commandsOf(buffer: Buffer): List<List<String>> {
        val reader = RespReader(input = DrainedInput(buffer.readByteArray()), limits = LIMITS)
        val commands = mutableListOf<List<String>>()
        while (true) {
            val frame = reader.read() as? RespRead.Frame ?: return commands
            commands += argumentsOf(frame.reply)
        }
    }

    private fun argumentsOf(reply: Reply): List<String> {
        val elements = (reply as Reply.Elements).items
        return elements.map { element -> (element as Reply.Bulk).value.decodeToString() }
    }

    private companion object {
        private const val HUNG_UP: String = "the scripted server hung up"
        private const val REFUSED: String = "the scripted server refused the write"
        private val LIMITS = ReplyLimitsBuilder().build()
    }
}
