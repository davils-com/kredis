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

import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.internal.transport.TransportWrite
import com.davils.kredis.core.internal.transport.drainInto
import kotlinx.io.Buffer
import kotlinx.io.write
import java.nio.ByteBuffer

internal class PlainChannel(private val io: SocketIo, bufferSize: Int) : TransportChannel {
    private val inbound: ByteBuffer = ByteBuffer.allocateDirect(bufferSize)

    private val outbound: ByteBuffer = ByteBuffer.allocateDirect(bufferSize)

    override suspend fun read(buffer: Buffer): TransportRead {
        inbound.clear()
        return when (val outcome = io.read(inbound)) {
            is SocketOutcome.Failed -> TransportRead.Ended(outcome.reason)
            is SocketOutcome.Done -> received(buffer, outcome.count)
        }
    }

    override suspend fun write(buffer: Buffer): TransportWrite {
        while (!buffer.exhausted()) {
            outbound.clear()
            buffer.drainInto(outbound)
            outbound.flip()
            val outcome = io.writeFully(outbound)
            if (outcome is SocketOutcome.Failed) return TransportWrite.Failed(outcome.reason)
        }
        return TransportWrite.Written
    }

    override fun close() {
        io.close()
    }

    private fun received(buffer: Buffer, count: Int): TransportRead {
        if (count < 0) return TransportRead.Ended(PEER_CLOSED)
        inbound.flip()
        val _ = buffer.write(inbound)
        return TransportRead.Read(count)
    }

    private companion object {
        private const val PEER_CLOSED: String = "the server closed the connection"
    }
}
