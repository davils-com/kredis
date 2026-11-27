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

package com.davils.kredis.core.internal.transport.fixture

import java.io.IOException
import java.net.SocketAddress
import java.net.SocketOption
import java.nio.ByteBuffer
import java.nio.channels.AsynchronousSocketChannel
import java.nio.channels.CompletionHandler
import java.nio.channels.spi.AsynchronousChannelProvider
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

internal class MemorySocket private constructor() : AsynchronousSocketChannel(AsynchronousChannelProvider.provider()) {
    private val lock = Any()

    private val inbound = ArrayDeque<ByteArray>()

    private var waiting: PendingRead? = null

    private var peer: MemorySocket? = null

    private var isClosed = false

    private val held = ArrayDeque<() -> Unit>()

    private var isHolding = false

    private var completedWrites = 0

    val writes: Int get() = synchronized(lock) { completedWrites }

    var isWriteHeld: Boolean
        get() = synchronized(lock) { isHolding }
        set(value) {
            val waiting = synchronized(lock) {
                isHolding = value
                val taken = held.toList()
                if (!isHolding) held.clear()
                taken.takeUnless { isHolding }.orEmpty()
            }
            waiting.forEach { write -> write() }
        }

    @Volatile
    var isReadFailing: Boolean = false

    @Volatile
    var isWriteFailing: Boolean = false

    fun inject(bytes: ByteArray) {
        received(bytes)
    }

    override fun <A> read(
        dst: ByteBuffer,
        timeout: Long,
        unit: TimeUnit,
        attachment: A,
        handler: CompletionHandler<Int, in A>,
    ) {
        if (isReadFailing) return handler.failed(IOException(READ_FAILED), attachment)
        val pending = PendingRead(dst) { count -> handler.completed(count, attachment) }
        val isReady = synchronized(lock) {
            val hasData = inbound.isNotEmpty() || isClosed
            if (!hasData) waiting = pending
            hasData
        }
        if (isReady) deliver(pending)
    }

    override fun <A> write(
        src: ByteBuffer,
        timeout: Long,
        unit: TimeUnit,
        attachment: A,
        handler: CompletionHandler<Int, in A>,
    ) {
        if (isWriteFailing) return handler.failed(IOException(WRITE_FAILED), attachment)
        val isHeld = synchronized(lock) {
            if (isHolding) {
                held.addLast {
                    write(src = src, timeout = timeout, unit = unit, attachment = attachment, handler = handler)
                }
            }
            isHolding
        }
        if (isHeld) return
        val bytes = ByteArray(src.remaining())
        src.get(bytes)
        synchronized(lock) { completedWrites++ }
        peer?.received(bytes)
        handler.completed(bytes.size, attachment)
    }

    override fun close() {
        val remote = synchronized(lock) {
            isClosed = true
            peer
        }
        remote?.hungUp()
        wake()
    }

    override fun isOpen(): Boolean = synchronized(lock) { !isClosed }

    override fun bind(local: SocketAddress?): AsynchronousSocketChannel = this

    override fun <T : Any?> setOption(name: SocketOption<T>?, value: T): AsynchronousSocketChannel = this

    override fun <T : Any?> getOption(name: SocketOption<T>?): T = throw UnsupportedOperationException(UNSUPPORTED)

    override fun supportedOptions(): Set<SocketOption<*>> = emptySet()

    override fun shutdownInput(): AsynchronousSocketChannel = this

    override fun shutdownOutput(): AsynchronousSocketChannel = this

    override fun getRemoteAddress(): SocketAddress? = null

    override fun getLocalAddress(): SocketAddress? = null

    @Suppress("ForbiddenVoid")
    override fun <A : Any?> connect(remote: SocketAddress?, attachment: A, handler: CompletionHandler<Void?, in A>) {
        handler.completed(null, attachment)
    }

    @Suppress("ForbiddenVoid")
    override fun connect(remote: SocketAddress?): Future<Void> = throw UnsupportedOperationException(UNSUPPORTED)

    override fun read(dst: ByteBuffer?): Future<Int> = throw UnsupportedOperationException(UNSUPPORTED)

    override fun <A : Any?> read(
        dsts: Array<out ByteBuffer>?,
        offset: Int,
        length: Int,
        timeout: Long,
        unit: TimeUnit?,
        attachment: A,
        handler: CompletionHandler<Long, in A>?,
    ): Unit = throw UnsupportedOperationException(UNSUPPORTED)

    override fun write(src: ByteBuffer?): Future<Int> = throw UnsupportedOperationException(UNSUPPORTED)

    override fun <A : Any?> write(
        srcs: Array<out ByteBuffer>?,
        offset: Int,
        length: Int,
        timeout: Long,
        unit: TimeUnit?,
        attachment: A,
        handler: CompletionHandler<Long, in A>?,
    ): Unit = throw UnsupportedOperationException(UNSUPPORTED)

    private fun received(bytes: ByteArray) {
        synchronized(lock) { inbound.addLast(bytes) }
        wake()
    }

    private fun hungUp() {
        synchronized(lock) { isClosed = true }
        wake()
    }

    private fun wake() {
        val pending = synchronized(lock) {
            val found = waiting
            waiting = null
            found
        }
        pending?.let(::deliver)
    }

    private fun deliver(pending: PendingRead) {
        val count = synchronized(lock) { taken(pending.target) }
        pending.complete(count)
    }

    private fun taken(target: ByteBuffer): Int {
        val next = inbound.removeFirstOrNull() ?: return END_OF_STREAM
        val count = minOf(a = next.size, b = target.remaining())
        target.put(next, 0, count)
        if (count < next.size) inbound.addFirst(next.copyOfRange(fromIndex = count, toIndex = next.size))
        return count
    }

    private data class PendingRead(val target: ByteBuffer, val complete: (Int) -> Unit)

    companion object {
        private const val END_OF_STREAM: Int = -1
        private const val READ_FAILED: String = "the memory socket refused the read"
        private const val WRITE_FAILED: String = "the memory socket refused the write"
        private const val UNSUPPORTED: String = "the memory socket does not support this"

        fun pair(): Pair<MemorySocket, MemorySocket> {
            val client = MemorySocket()
            val server = MemorySocket()
            client.peer = server
            server.peer = client
            return client to server
        }
    }
}
