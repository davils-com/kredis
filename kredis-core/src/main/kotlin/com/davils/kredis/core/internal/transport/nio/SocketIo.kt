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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.core.internal.transport.nio

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.annotation.DavilsPlatformBinding
import com.davils.kore.core.failure.contained
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.AsynchronousChannelGroup
import java.nio.channels.AsynchronousSocketChannel
import java.nio.channels.CompletionHandler
import kotlin.coroutines.resume

@DavilsPlatformBinding
internal class SocketIo(private val channel: AsynchronousSocketChannel) {
    @Suppress("ForbiddenVoid")
    suspend fun connect(address: InetSocketAddress): SocketOutcome = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { close() }
        channel.connect(address, Unit, handler<Void?>(continuation) { 0 })
    }

    suspend fun read(buffer: ByteBuffer): SocketOutcome = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { close() }
        channel.read(buffer, Unit, handler<Int>(continuation) { count -> count })
    }

    suspend fun writeFully(buffer: ByteBuffer): SocketOutcome {
        while (buffer.hasRemaining()) {
            val written = write(buffer)
            if (written is SocketOutcome.Failed) return written
        }
        return SocketOutcome.Done(0)
    }

    fun close() {
        contained { channel.close() }
    }

    private suspend fun write(buffer: ByteBuffer): SocketOutcome = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { close() }
        channel.write(buffer, Unit, handler<Int>(continuation) { count -> count })
    }

    private fun <V> handler(
        continuation: CancellableContinuation<SocketOutcome>,
        count: (V) -> Int,
    ): CompletionHandler<V, Unit> = object : CompletionHandler<V, Unit> {
        override fun completed(result: V, attachment: Unit) {
            continuation.resume(SocketOutcome.Done(count(result)))
        }

        override fun failed(failure: Throwable, attachment: Unit) {
            continuation.resume(SocketOutcome.Failed(failure.toString()))
        }
    }

    companion object {
        fun open(group: AsynchronousChannelGroup?, isTcpNoDelay: Boolean, isKeepAlive: Boolean): SocketIo {
            val channel = AsynchronousSocketChannel.open(group)
            channel.setOption(StandardSocketOptions.TCP_NODELAY, isTcpNoDelay)
            channel.setOption(StandardSocketOptions.SO_KEEPALIVE, isKeepAlive)
            return SocketIo(channel)
        }
    }
}
