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

package com.davils.kredis.commands.fixture

import com.davils.kredis.fixture.server.RedisServer
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign

internal class DroppingProxy(private val upstream: RedisServer, private val trigger: String) : AutoCloseable {
    private val listener = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
    private val dropped = AtomicBoolean(false)
    private val triggered = AtomicInt(0)

    val port: Int get() = listener.localPort

    val sightings: Int get() = triggered.load()

    fun start() {
        Thread.ofVirtual().start(::accept)
    }

    private fun accept() {
        var client = runCatching { listener.accept() }.getOrNull()
        while (client != null) {
            val accepted = client
            Thread.ofVirtual().start { relay(accepted) }
            client = runCatching { listener.accept() }.getOrNull()
        }
    }

    private fun relay(client: Socket) {
        val server = Socket(upstream.host, upstream.port.value)
        val silenced = AtomicBoolean(false)
        Thread.ofVirtual().start { pipe(server = server, client = client, silenced = silenced) }
        val input = client.getInputStream()
        val output = server.getOutputStream()
        val buffer = ByteArray(BUFFER)
        var isOpen = true
        while (isOpen) {
            val read = runCatching { input.read(buffer) }.getOrDefault(-1)
            isOpen = read >= 0
            val chunk = buffer.copyOf(read.coerceAtLeast(0))
            val isTrigger = chunk.decodeToString().contains(trigger)
            if (isTrigger) triggered += 1
            val isDropping = isTrigger && dropped.compareAndSet(expectedValue = false, newValue = true)
            if (isDropping) silenced.store(true)
            if (isOpen) ignoringFailure { output.write(chunk) }
        }
        ignoringFailure { server.close() }
    }

    private fun pipe(server: Socket, client: Socket, silenced: AtomicBoolean) {
        val input = server.getInputStream()
        val output = client.getOutputStream()
        val buffer = ByteArray(BUFFER)
        var read = runCatching { input.read(buffer) }.getOrDefault(-1)
        while (read >= 0) {
            val isSilenced = silenced.load()
            if (isSilenced) client.close()
            if (!isSilenced) ignoringFailure { output.write(buffer, 0, read) }
            read = runCatching { input.read(buffer) }.getOrDefault(-1)
        }
    }

    override fun close() {
        listener.close()
    }

    private fun ignoringFailure(block: () -> Unit) {
        val _ = runCatching(block)
    }

    private companion object {
        const val BACKLOG: Int = 16
        const val BUFFER: Int = 8_192
    }
}
