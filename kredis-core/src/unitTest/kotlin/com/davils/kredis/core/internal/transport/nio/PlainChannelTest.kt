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

package com.davils.kredis.core.internal.transport.nio

import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.internal.transport.fixture.MemorySocket
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString

private const val SMALL: Int = 4
private const val LARGE: Int = 64 * 1_024
private const val MESSAGE: String = "PING PONG"

private fun bufferOf(text: String): Buffer {
    val buffer = Buffer()
    buffer.writeString(text)
    return buffer
}

class PlainChannelTest : FunSpec({
    context("a plain channel") {
        test("writes in pieces of its buffer and reads what arrives") {
            val (clientSocket, serverSocket) = MemorySocket.pair()
            val client = PlainChannel(SocketIo(clientSocket), SMALL)
            val server = PlainChannel(SocketIo(serverSocket), SMALL)
            client.write(bufferOf(MESSAGE)) shouldBe TransportWrite.Written
            val received = Buffer()
            while (received.size < MESSAGE.length) server.read(received).shouldBeInstanceOf<TransportRead.Read>()
            received.readString() shouldBe MESSAGE
        }

        test("fills its buffer from every segment of a write before it writes to the socket") {
            val (clientSocket, serverSocket) = MemorySocket.pair()
            val client = PlainChannel(SocketIo(clientSocket), LARGE)
            val server = PlainChannel(SocketIo(serverSocket), LARGE)
            val large = "x".repeat(LARGE)
            client.write(bufferOf(large)) shouldBe TransportWrite.Written
            clientSocket.writes shouldBe 1
            val received = Buffer()
            while (received.size < LARGE) server.read(received).shouldBeInstanceOf<TransportRead.Read>()
            received.readString() shouldBe large
        }

        test("ends reading when the server closes the connection") {
            val (clientSocket, serverSocket) = MemorySocket.pair()
            val client = PlainChannel(SocketIo(clientSocket), SMALL)
            PlainChannel(SocketIo(serverSocket), SMALL).close()
            client.read(Buffer()) shouldBe TransportRead.Ended("the server closed the connection")
        }

        test("ends reading and refuses writing when the socket fails") {
            val (clientSocket, _) = MemorySocket.pair()
            val client = PlainChannel(SocketIo(clientSocket), SMALL)
            clientSocket.isReadFailing = true
            client.read(Buffer()).shouldBeInstanceOf<TransportRead.Ended>().reason shouldContain "refused the read"
            clientSocket.isWriteFailing = true
            val failed = client.write(bufferOf("PING")).shouldBeInstanceOf<TransportWrite.Failed>()
            failed.reason shouldContain "refused the write"
        }
    }
})
