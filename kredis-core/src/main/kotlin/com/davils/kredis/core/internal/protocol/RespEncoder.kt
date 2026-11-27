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

package com.davils.kredis.core.internal.protocol

import com.davils.kredis.core.codec.Numbers
import com.davils.kredis.core.reply.Reply
import kotlinx.io.Buffer
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.io.write
import kotlinx.io.writeString

internal object RespEncoder {
    private const val NOT_A_NUMBER: String = "nan"

    fun encode(reply: Reply, sink: Buffer) {
        when (reply) {
            is Reply.Status -> line(sink, RespMarkers.STATUS, reply.text)
            is Reply.Error -> line(sink, RespMarkers.ERROR, reply.text)
            is Reply.Integer -> line(sink, RespMarkers.INTEGER, reply.value.toString())
            is Reply.Bulk -> bulk(sink, RespMarkers.BULK, reply.value)
            is Reply.Verbatim -> bulk(sink, RespMarkers.VERBATIM, "${reply.format}:${reply.text}".encodeToByteString())
            Reply.Nil -> line(sink, RespMarkers.NIL, "")
            is Reply.Bool -> line(sink, RespMarkers.BOOL, flagOf(reply.isTrue))
            is Reply.Decimal -> line(sink, RespMarkers.DECIMAL, decimalOf(reply.value))
            is Reply.BigNumber -> line(sink, RespMarkers.BIG_NUMBER, reply.digits)
            is Reply.Elements -> aggregate(sink, RespMarkers.ARRAY, reply.items)
            is Reply.Members -> aggregate(sink, RespMarkers.SET, reply.items)
            is Reply.Push -> aggregate(sink, RespMarkers.PUSH, reply.elements)
            is Reply.Entries -> entries(sink, reply)
        }
    }

    private fun line(sink: Buffer, marker: Char, text: String) {
        sink.writeString("$marker$text${RespMarkers.CRLF}")
    }

    private fun bulk(sink: Buffer, marker: Char, bytes: ByteString) {
        line(sink, marker, bytes.size.toString())
        sink.write(bytes)
        sink.writeString(RespMarkers.CRLF)
    }

    private fun aggregate(sink: Buffer, marker: Char, items: List<Reply>) {
        line(sink, marker, items.size.toString())
        items.forEach { item -> encode(item, sink) }
    }

    private fun entries(sink: Buffer, reply: Reply.Entries) {
        line(sink, RespMarkers.MAP, reply.items.size.toString())
        reply.items.forEach { entry ->
            encode(entry.key, sink)
            encode(entry.value, sink)
        }
    }

    private fun flagOf(value: Boolean): String {
        if (value) return RespMarkers.TRUE
        return RespMarkers.FALSE
    }

    private fun decimalOf(value: Double): String {
        if (value.isNaN()) return NOT_A_NUMBER
        return Numbers.text(value)
    }
}
