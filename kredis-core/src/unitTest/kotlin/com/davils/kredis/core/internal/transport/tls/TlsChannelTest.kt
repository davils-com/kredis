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

import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.internal.transport.fixture.TlsPeers
import com.davils.kredis.fixture.pki.TestPki
import com.davils.krypt.tls.NamedGroup
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString
import java.nio.ByteBuffer
import javax.net.ssl.SSLEngineResult
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val LARGE: Int = 100_000
private const val RECORD: Int = 16_384
private const val GARBAGE: Int = 100
private const val AFTER: String = "after"
private const val GROWN: String = "grown"
private const val GROWTHS: Int = 3
private const val UNDERFLOWS: Int = 16
private const val PEER_CLOSED: String = "the server closed the TLS session"
private const val OVERSIZED: String = "a TLS record exceeds the buffers of the session"

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.tasks(): CoroutineDispatcher = UnconfinedTestDispatcher(testScheduler)

private val CLASSICAL: List<NamedGroup> = listOf(NamedGroup.X25519, NamedGroup.Secp256r1)

private suspend fun handshaken(tasks: CoroutineDispatcher): TlsPeers = coroutineScope {
    val peers = TlsPeers.of(tasks)
    val server = async { peers.server.handshake() }
    peers.client.handshake() shouldBe null
    server.await() shouldBe null
    peers
}

private fun bufferOf(text: String): Buffer {
    val buffer = Buffer()
    buffer.writeString(text)
    return buffer
}

private suspend fun TlsChannel.received(size: Int): String {
    val buffer = Buffer()
    while (buffer.size < size) read(buffer).shouldBeInstanceOf<TransportRead.Read>()
    return buffer.readString()
}

private suspend fun TlsChannel.ended(): String = read(Buffer()).shouldBeInstanceOf<TransportRead.Ended>().reason

@OptIn(ExperimentalAtomicApi::class)
class TlsChannelTest : FunSpec({
    context("a TLS channel").config(coroutineTestScope = true) {
        test("carries what both sides write after the handshake, however many records it takes") {
            val peers = handshaken(tasks())
            peers.client.write(bufferOf("PING")) shouldBe TransportWrite.Written
            peers.server.received("PING".length) shouldBe "PING"
            val large = "x".repeat(LARGE)
            peers.server.write(bufferOf(large)) shouldBe TransportWrite.Written
            peers.client.received(LARGE) shouldBe large
        }

        test("gathers the records of a large write into at most one socket write per full record") {
            val peers = handshaken(tasks())
            val before = peers.clientSocket.writes
            val large = "y".repeat(LARGE)
            peers.client.write(bufferOf(large)) shouldBe TransportWrite.Written
            peers.server.received(LARGE) shouldBe large
            peers.clientSocket.writes - before shouldBeLessThanOrEqual (LARGE + RECORD - 1) / RECORD
        }

        test("refuses a server it does not trust") {
            val peers = TlsPeers.of(tasks(), TestPki.create())
            val server = async { peers.server.handshake() }
            peers.client.handshake().shouldNotBeNull()
            server.cancel()
        }

        test("reaches a server without a hybrid group only when the application names a classical one") {
            val refused = TlsPeers.of(tasks(), serverGroups = CLASSICAL)
            val refusing = async { refused.server.handshake() }
            refused.client.handshake().shouldNotBeNull()
            refusing.cancel()
            val named = TlsPeers.of(tasks(), clientGroups = CLASSICAL, serverGroups = CLASSICAL)
            val server = async { named.server.handshake() }
            named.client.handshake() shouldBe null
            server.await() shouldBe null
        }

        test("refuses a handshake that settles on TLS 1.2") {
            val peers = TlsPeers.of(
                dispatcher = tasks(),
                serverProtocols = listOf("TLSv1.2"),
                clientGroups = CLASSICAL,
                serverGroups = CLASSICAL,
            )
            val server = async { peers.server.handshake() }
            peers.client.handshake() shouldBe "the handshake settled on TLSv1.2 instead of TLSv1.3"
            server.cancel()
        }

        test("closes its socket when the handshake is cancelled while a task of the engine runs") {
            val peers = TlsPeers.of(tasks())
            val running = AtomicReference<Job?>(null)
            peers.clientEngine.tasks += Runnable { running.load()?.cancel() }
            val attempt = launch(start = CoroutineStart.LAZY) { peers.client.handshake() }
            running.store(attempt)
            attempt.start()
            attempt.join()
            attempt.isCancelled shouldBe true
            peers.clientSocket.isOpen shouldBe false
        }

        test("closes its socket when the handshake fails") {
            val peers = TlsPeers.of(tasks(), TestPki.create())
            val server = async { peers.server.handshake() }
            peers.client.handshake().shouldNotBeNull()
            peers.clientSocket.isOpen shouldBe false
            server.cancel()
        }

        test("refuses to begin a handshake on a session that is closed") {
            val peers = TlsPeers.of(tasks())
            peers.client.close()
            peers.client.handshake().shouldNotBeNull()
        }

        test("refuses to write once the session is closed") {
            val peers = handshaken(tasks())
            peers.client.close()
            peers.client.write(bufferOf("PING")) shouldBe TransportWrite.Failed("the TLS session was closed")
        }

        test("ends reading when the server drops the connection") {
            val peers = handshaken(tasks())
            peers.server.close()
            peers.client.ended() shouldBe PEER_CLOSED
        }

        test("ends reading when the server ends the TLS session") {
            val peers = handshaken(tasks())
            peers.serverEngine.closeOutbound()
            val notice = ByteBuffer.allocate(peers.serverEngine.session.packetBufferSize)
            peers.serverEngine.wrap(ByteBuffer.allocate(0), notice)
            notice.flip()
            val bytes = ByteArray(notice.remaining())
            notice.get(bytes)
            peers.clientSocket.inject(bytes)
            peers.client.ended() shouldBe PEER_CLOSED
        }

        test("ends reading on bytes that are no TLS record") {
            val peers = handshaken(tasks())
            peers.clientSocket.inject(ByteArray(GARBAGE) { 1 })
            peers.client.ended() shouldContain "SSL"
        }

        test("ends reading and refuses writing when the socket fails") {
            val peers = handshaken(tasks())
            peers.clientSocket.isReadFailing = true
            peers.client.ended() shouldContain "refused the read"
            peers.clientSocket.isWriteFailing = true
            val failed = peers.client.write(bufferOf("PING")).shouldBeInstanceOf<TransportWrite.Failed>()
            failed.reason shouldContain "refused the write"
        }

        test("answers a key update of the server and reads on") {
            val peers = handshaken(tasks())
            peers.serverEngine.beginHandshake()
            peers.server.write(bufferOf(AFTER)) shouldBe TransportWrite.Written
            peers.client.received(AFTER.length) shouldBe AFTER
        }

        test("ends reading when it cannot answer a key update") {
            val peers = handshaken(tasks())
            peers.serverEngine.beginHandshake()
            peers.server.write(bufferOf(AFTER)) shouldBe TransportWrite.Written
            peers.clientSocket.isWriteFailing = true
            peers.client.ended() shouldContain "refused the write"
        }

        test("grows its buffer for a large record and refuses a record past four times its size") {
            val peers = handshaken(tasks())
            peers.clientEngine.unwraps += SSLEngineResult.Status.BUFFER_OVERFLOW
            peers.server.write(bufferOf(GROWN)) shouldBe TransportWrite.Written
            peers.client.received(GROWN.length) shouldBe GROWN
            peers.clientEngine.unwraps += List(GROWTHS) { SSLEngineResult.Status.BUFFER_OVERFLOW }
            peers.server.write(bufferOf("never")) shouldBe TransportWrite.Written
            peers.client.ended() shouldBe OVERSIZED
        }

        test("refuses a record that never fits its buffers") {
            val peers = handshaken(tasks())
            peers.clientEngine.unwraps += List(UNDERFLOWS) { SSLEngineResult.Status.BUFFER_UNDERFLOW }
            val packet = peers.clientEngine.session.packetBufferSize
            peers.clientSocket.inject(ByteArray(packet * UNDERFLOWS))
            peers.client.ended() shouldBe OVERSIZED
        }

        test("runs the tasks the engine asks for after a write") {
            val peers = handshaken(tasks())
            val ran = AtomicBoolean(false)
            peers.clientEngine.tasks += Runnable { ran.store(true) }
            peers.client.write(bufferOf("PING")) shouldBe TransportWrite.Written
            ran.load() shouldBe true
            peers.server.received("PING".length) shouldBe "PING"
        }
    }
})
