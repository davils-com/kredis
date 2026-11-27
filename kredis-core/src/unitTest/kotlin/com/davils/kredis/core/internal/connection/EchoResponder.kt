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

package com.davils.kredis.core.internal.connection

import com.davils.kredis.core.internal.protocol.RespEncoder
import com.davils.kredis.core.internal.protocol.RespFill
import com.davils.kredis.core.internal.protocol.RespRead
import com.davils.kredis.core.internal.protocol.RespReader
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.TransportRead
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import kotlinx.io.Buffer

internal class EchoResponder(private val channel: TransportChannel) {
    private val reader = RespReader(input = ::filled, limits = ReplyLimitsBuilder().build())

    suspend fun answer() {
        while (true) {
            val read = reader.read() as? RespRead.Frame ?: return
            val words = (read.reply as Reply.Elements).items
            val sink = Buffer()
            RespEncoder.encode(words.last(), sink)
            channel.write(sink)
        }
    }

    private suspend fun filled(buffer: Buffer): RespFill = when (val read = channel.read(buffer)) {
        is TransportRead.Read -> RespFill.Filled
        is TransportRead.Ended -> RespFill.Ended(read.reason)
    }
}
