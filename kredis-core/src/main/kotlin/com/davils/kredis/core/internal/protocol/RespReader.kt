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

import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyLimits
import kotlinx.io.Buffer
import kotlinx.io.bytestring.ByteString
import kotlinx.io.indexOf
import kotlinx.io.readByteString
import kotlinx.io.readString

internal class RespReader(private val input: RespInput, private val limits: ReplyLimits) {
    private val buffer = Buffer()

    private val budget = ReplyBudget(limits)

    val size: Long get() = budget.spent

    suspend fun read(): RespRead {
        budget.reset()
        return frame(depth = 0)
    }

    private suspend fun frame(depth: Int): RespRead {
        if (depth > limits.maxDepth) return RespRead.Malformed("the reply nests deeper than ${limits.maxDepth}")
        return when (val line = line()) {
            is LineRead.Line -> described(line, depth)
            is LineRead.Failed -> line.read
        }
    }

    private suspend fun described(line: LineRead.Line, depth: Int): RespRead {
        val read = header(line, depth)
        if (!isAttribute(line) || read !is RespRead.Frame) return read
        return when (val next = line()) {
            is LineRead.Line -> attributed(next, depth)
            is LineRead.Failed -> next.read
        }
    }

    private suspend fun attributed(line: LineRead.Line, depth: Int): RespRead {
        if (isAttribute(line)) return RespRead.Malformed(REPEATED_ATTRIBUTE)
        return header(line, depth)
    }

    private fun isAttribute(line: LineRead.Line): Boolean = line.text.firstOrNull() == RespMarkers.ATTRIBUTE

    private suspend fun header(line: LineRead.Line, depth: Int): RespRead {
        val spent = budget.bytes(line.size)
        val reader = line.text.firstOrNull()?.let(readers::get)
        if (spent != null || reader == null) return RespRead.Malformed(spent ?: UNKNOWN_MARKER)
        return reader(this, line.text.substring(1), depth)
    }

    private fun frameOf(reply: Reply): RespRead = RespRead.Frame(reply)

    private suspend fun bulk(body: String, reply: (ByteString) -> Reply): RespRead =
        when (val size = RespScalars.sizeOf(body, limits.maxBulkLength.toLong(), BULK)) {
            SizeRead.Null -> frameOf(Reply.Nil)
            is SizeRead.Invalid -> RespRead.Malformed(size.reason)
            is SizeRead.Size -> content(size.value, reply)
        }

    private suspend fun content(length: Int, reply: (ByteString) -> Reply): RespRead {
        val spent = budget.bytes(length.toLong() + 2)
        if (spent != null) return RespRead.Malformed(spent)
        return await(length.toLong() + 2) ?: terminated(length, reply)
    }

    private fun terminated(length: Int, reply: (ByteString) -> Reply): RespRead {
        val bytes = buffer.readByteString(length)
        if (!isTerminated()) return RespRead.Malformed("a bulk string did not end with CRLF")
        return frameOf(reply(bytes))
    }

    private suspend fun aggregate(body: String, depth: Int, width: Int, reply: (List<Reply>) -> Reply): RespRead =
        when (val size = RespScalars.sizeOf(body, limits.maxAggregateSize.toLong(), AGGREGATE)) {
            SizeRead.Null -> frameOf(Reply.Nil)
            is SizeRead.Invalid -> RespRead.Malformed(size.reason)
            is SizeRead.Size -> counted(size.value * width, depth, reply)
        }

    private suspend fun counted(count: Int, depth: Int, reply: (List<Reply>) -> Reply): RespRead {
        val spent = budget.elements(count)
        if (spent != null) return RespRead.Malformed(spent)
        return elements(count, depth, reply)
    }

    private suspend fun elements(count: Int, depth: Int, reply: (List<Reply>) -> Reply): RespRead {
        val items = ArrayList<Reply>(count.coerceAtMost(INITIAL_CAPACITY))
        repeat(count) {
            val element = frame(depth + 1)
            if (element !is RespRead.Frame) return element
            items += element.reply
        }
        return frameOf(reply(items))
    }

    private suspend fun line(): LineRead {
        var scanned = 0L
        while (true) {
            val end = buffer.indexOf(byte = RespMarkers.LF, startIndex = scanned)
            if (end >= 0) return lineUntil(end)
            scanned = buffer.size
            val stalled = stalled()
            if (stalled != null) return stalled
        }
    }

    private suspend fun stalled(): LineRead? {
        if (buffer.size > limits.maxLineLength) return tooLong()
        val ended = input.fill(buffer) as? RespFill.Ended
        return ended?.let { fill -> LineRead.Failed(RespRead.Ended(fill.reason)) }
    }

    private fun lineUntil(end: Long): LineRead {
        val problem = tooLong().takeIf { end > limits.maxLineLength }
            ?: unterminated().takeIf { end == 0L || buffer[end - 1] != RespMarkers.CR }
        if (problem != null) return problem
        val text = buffer.readString(end - 1)
        buffer.skip(2)
        return LineRead.Line(text = text, size = end + 1)
    }

    private fun isTerminated(): Boolean = buffer.readByte() == RespMarkers.CR && buffer.readByte() == RespMarkers.LF

    private fun tooLong(): LineRead = LineRead.Failed(
        RespRead.Malformed("a line exceeds ${limits.maxLineLength} bytes"),
    )

    private fun unterminated(): LineRead = LineRead.Failed(RespRead.Malformed("a line did not end with CRLF"))

    private suspend fun await(bytes: Long): RespRead? {
        while (buffer.size < bytes) {
            val ended = input.fill(buffer) as? RespFill.Ended ?: continue
            return RespRead.Ended(ended.reason)
        }
        return null
    }

    private companion object {
        private const val BULK: String = "bulk string"
        private const val AGGREGATE: String = "aggregate"
        private const val INITIAL_CAPACITY: Int = 1_024
        private const val UNKNOWN_MARKER: String = "the reply starts with no known type marker"
        private const val REPEATED_ATTRIBUTE: String = "a reply carries more than one attribute"

        private val readers: Map<Char, suspend RespReader.(String, Int) -> RespRead> = mapOf(
            RespMarkers.STATUS to { body, _ -> frameOf(Reply.Status(body)) },
            RespMarkers.ERROR to { body, _ -> frameOf(Reply.Error(body)) },
            RespMarkers.INTEGER to { body, _ -> RespScalars.integer(body) },
            RespMarkers.BULK to { body, _ -> bulk(body) { bytes -> Reply.Bulk(bytes) } },
            RespMarkers.BULK_ERROR to { body, _ -> bulk(body, RespScalars::bulkError) },
            RespMarkers.VERBATIM to { body, _ -> bulk(body, RespScalars::verbatim) },
            RespMarkers.NIL to { _, _ -> frameOf(Reply.Nil) },
            RespMarkers.BOOL to { body, _ -> RespScalars.bool(body) },
            RespMarkers.DECIMAL to { body, _ -> RespScalars.decimal(body) },
            RespMarkers.BIG_NUMBER to { body, _ -> RespScalars.big(body) },
            RespMarkers.ARRAY to { body, depth -> aggregate(body, depth, 1) { items -> Reply.Elements(items) } },
            RespMarkers.SET to { body, depth -> aggregate(body, depth, 1) { items -> Reply.Members(items) } },
            RespMarkers.PUSH to { body, depth -> aggregate(body, depth, 1) { items -> Reply.Push(items) } },
            RespMarkers.MAP to { body, depth ->
                aggregate(
                    body = body,
                    depth = depth,
                    width = 2,
                    reply = RespScalars::entries,
                )
            },
            RespMarkers.ATTRIBUTE to { body, depth -> aggregate(body = body, depth = depth, width = 2) { Reply.Nil } },
        )
    }
}
