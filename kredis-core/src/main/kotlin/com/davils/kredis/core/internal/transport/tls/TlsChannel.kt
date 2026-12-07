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

package com.davils.kredis.core.internal.transport.tls

import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.internal.transport.drainInto
import com.davils.kredis.core.internal.transport.nio.SocketIo
import com.davils.kredis.core.internal.transport.nio.SocketOutcome
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.write
import java.nio.ByteBuffer
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLException

internal class TlsChannel(
    private val io: SocketIo,
    private val engine: SSLEngine,
    private val tasks: CoroutineDispatcher,
) : TransportChannel {
    private val packetSize: Int = engine.session.packetBufferSize

    private val applicationSize: Int = engine.session.applicationBufferSize

    private var netIn: ByteBuffer = ByteBuffer.allocate(packetSize)

    private var appIn: ByteBuffer = ByteBuffer.allocate(applicationSize)

    private val netOut: ByteBuffer = ByteBuffer.allocate(packetSize * RECORDS_PER_WRITE)

    private val appOut: ByteBuffer = ByteBuffer.allocate(applicationSize * RECORDS_PER_WRITE)

    private val wrapLock = Mutex()

    suspend fun handshake(): String? {
        var refusal: String? = UNFINISHED
        try {
            refusal = began() ?: handshaken() ?: outdated()
            return refusal
        } finally {
            if (refusal != null) close()
        }
    }

    private fun outdated(): String? {
        val protocol = engine.session.protocol
        return "the handshake settled on $protocol instead of $TLS_13".takeUnless { protocol == TLS_13 }
    }

    override suspend fun read(buffer: Buffer): TransportRead {
        while (true) {
            if (appIn.position() > 0) return delivered(buffer)
            val failure = unwrapStep() ?: afterUnwrap() ?: continue
            return TransportRead.Ended(failure)
        }
    }

    override suspend fun write(buffer: Buffer): TransportWrite = wrapLock.withLock {
        while (!buffer.exhausted()) {
            appOut.clear()
            buffer.drainInto(appOut)
            appOut.flip()
            val failure = wrapAll(appOut)
            if (failure != null) return@withLock TransportWrite.Failed(failure)
        }
        TransportWrite.Written
    }

    override fun close() {
        engine.closeOutbound()
        io.close()
    }

    private fun began(): String? = try {
        engine.beginHandshake()
        null
    } catch (refused: SSLException) {
        refused.toString()
    }

    private suspend fun handshaken(): String? {
        while (true) {
            val outcome = handshakeStep() ?: continue
            return outcome.takeIf { reason -> reason != DONE }
        }
    }

    private suspend fun handshakeStep(): String? {
        val step = handshakeSteps[engine.handshakeStatus] ?: return DONE
        return step(this)
    }

    private suspend fun afterUnwrap(): String? {
        if (engine.handshakeStatus == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING) return null
        return handshaken()
    }

    private fun delivered(buffer: Buffer): TransportRead {
        appIn.flip()
        val count = appIn.remaining()
        val _ = buffer.write(appIn)
        appIn.clear()
        return TransportRead.Read(count)
    }

    private suspend fun unwrapStep(): String? {
        netIn.flip()
        val result = try {
            engine.unwrap(netIn, appIn)
        } catch (refused: SSLException) {
            netIn.compact()
            return refused.toString()
        }
        netIn.compact()
        return unwrapSteps[result.status]?.invoke(this)
    }

    private suspend fun fill(): String? {
        if (!netIn.hasRemaining()) netIn = enlarged(netIn, packetSize) ?: return OVERSIZED
        return when (val outcome = io.read(netIn)) {
            is SocketOutcome.Failed -> outcome.reason
            is SocketOutcome.Done -> PEER_CLOSED.takeIf { outcome.count < 0 }
        }
    }

    private fun grownApplication(): String? {
        appIn = enlarged(appIn, applicationSize) ?: return OVERSIZED
        return null
    }

    private suspend fun wrapAll(source: ByteBuffer): String? {
        netOut.clear()
        while (source.hasRemaining()) {
            val failure = flushedWhenFull() ?: sealed(source)
            if (failure != null) return failure
        }
        return flushed()
    }

    private suspend fun wrapOnce(source: ByteBuffer): String? {
        netOut.clear()
        return sealed(source) ?: flushed()
    }

    private suspend fun sealed(source: ByteBuffer): String? = when (val step = wrapped(source)) {
        is TlsStep.Done -> afterSealing(step.result)
        is TlsStep.Broken -> step.reason
    }

    private suspend fun afterSealing(result: SSLEngineResult): String? {
        if (result.status == SSLEngineResult.Status.CLOSED) return LOCALLY_CLOSED
        return tasksAfter(result)
    }

    private suspend fun flushedWhenFull(): String? {
        if (netOut.remaining() >= packetSize) return null
        return flushed()
    }

    private suspend fun flushed(): String? {
        netOut.flip()
        val outcome = io.writeFully(netOut)
        netOut.clear()
        return (outcome as? SocketOutcome.Failed)?.reason
    }

    private fun wrapped(source: ByteBuffer): TlsStep = try {
        TlsStep.Done(engine.wrap(source, netOut))
    } catch (refused: SSLException) {
        TlsStep.Broken(refused.toString())
    }

    private suspend fun tasksAfter(result: SSLEngineResult): String? {
        if (result.handshakeStatus != SSLEngineResult.HandshakeStatus.NEED_TASK) return null
        return runTasks()
    }

    private suspend fun runTasks(): String? {
        while (true) {
            val task = engine.delegatedTask ?: return null
            withContext(tasks) { task.run() }
        }
    }

    private fun enlarged(buffer: ByteBuffer, size: Int): ByteBuffer? {
        val capacity = (buffer.capacity() * 2).coerceAtLeast(size)
        if (capacity > size * MAX_GROWTH) return null
        val bigger = ByteBuffer.allocate(capacity)
        buffer.flip()
        bigger.put(buffer)
        return bigger
    }

    private companion object {
        private const val DONE: String = "done"
        private const val TLS_13: String = "TLSv1.3"
        private const val UNFINISHED: String = "the handshake did not finish"
        private const val MAX_GROWTH: Int = 4
        private const val RECORDS_PER_WRITE: Int = 2
        private const val PEER_CLOSED: String = "the server closed the TLS session"
        private const val LOCALLY_CLOSED: String = "the TLS session was closed"
        private const val OVERSIZED: String = "a TLS record exceeds the buffers of the session"
        private val EMPTY: ByteBuffer = ByteBuffer.allocate(0)

        private val handshakeSteps: Map<SSLEngineResult.HandshakeStatus, suspend TlsChannel.() -> String?> = mapOf(
            SSLEngineResult.HandshakeStatus.NEED_WRAP to { wrapLock.withLock { wrapOnce(EMPTY) } },
            SSLEngineResult.HandshakeStatus.NEED_UNWRAP to { unwrapStep() },
            SSLEngineResult.HandshakeStatus.NEED_UNWRAP_AGAIN to { unwrapStep() },
            SSLEngineResult.HandshakeStatus.NEED_TASK to { runTasks() },
        )

        private val unwrapSteps: Map<SSLEngineResult.Status, suspend TlsChannel.() -> String?> = mapOf(
            SSLEngineResult.Status.BUFFER_UNDERFLOW to { fill() },
            SSLEngineResult.Status.BUFFER_OVERFLOW to { grownApplication() },
            SSLEngineResult.Status.CLOSED to { PEER_CLOSED },
        )
    }
}
