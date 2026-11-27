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

package com.davils.kredis.benchmark

import java.nio.ByteBuffer
import kotlin.text.Charsets.US_ASCII

internal class CommandReader {
    private var pending = ByteArray(INITIAL_BYTES)
    private var size = 0

    fun namesOf(input: ByteBuffer): List<String> {
        append(input)
        val names = mutableListOf<String>()
        var offset = 0
        var parsed = parsedAt(offset)
        while (parsed != null) {
            names += parsed.name
            offset = parsed.end
            parsed = parsedAt(offset)
        }
        compact(offset)
        return names
    }

    private fun append(input: ByteBuffer) {
        val incoming = input.remaining()
        val needed = size + incoming
        if (needed > pending.size) pending = pending.copyOf(maxOf(a = needed, b = pending.size * 2))
        input.get(pending, size, incoming)
        size = needed
    }

    private fun compact(offset: Int) {
        pending.copyInto(destination = pending, destinationOffset = 0, startIndex = offset, endIndex = size)
        size -= offset
    }

    private fun parsedAt(start: Int): Parsed? {
        val header = lineAt(start, ARRAY) ?: return null
        var cursor: Int? = header.end
        var name = ""
        for (index in 0 until header.value) {
            val length = cursor?.let { at -> lineAt(at, BULK) }
            val end = length?.let(::endOf)
            if (index == 0 && length != null && end != null) name = textOf(length)
            cursor = end
        }
        return cursor?.let { end -> Parsed(name = name, end = end) }
    }

    private fun endOf(length: Line): Int? {
        val end = length.end + length.value + TERMINATOR_BYTES
        return end.takeIf { found -> found <= size }
    }

    private fun textOf(length: Line): String {
        val text = String(bytes = pending, offset = length.end, length = length.value, charset = US_ASCII)
        return text.uppercase()
    }

    private fun lineAt(at: Int, marker: Byte): Line? {
        val terminator = terminatorFrom(at + 1)
        val isMarked = at < size && pending[at] == marker
        if (!isMarked || terminator == null) return null
        val digits = String(bytes = pending, offset = at + 1, length = terminator - at - 1, charset = US_ASCII)
        return Line(value = digits.toInt(), end = terminator + TERMINATOR_BYTES)
    }

    private fun terminatorFrom(from: Int): Int? {
        var index = from
        while (index + 1 < size && !isTerminatorAt(index)) index++
        return index.takeIf { found -> found + 1 < size }
    }

    private fun isTerminatorAt(index: Int): Boolean = pending[index] == CR && pending[index + 1] == LF

    private data class Line(val value: Int, val end: Int)

    private data class Parsed(val name: String, val end: Int)

    private companion object {
        private const val INITIAL_BYTES: Int = 64 * 1_024
        private const val TERMINATOR_BYTES: Int = 2
        private const val ARRAY: Byte = '*'.code.toByte()
        private const val BULK: Byte = '$'.code.toByte()
        private const val CR: Byte = '\r'.code.toByte()
        private const val LF: Byte = '\n'.code.toByte()
    }
}
