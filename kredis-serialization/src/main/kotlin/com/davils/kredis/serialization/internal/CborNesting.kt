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

package com.davils.kredis.serialization.internal

internal class CborNesting(private val bytes: ByteArray, private val maxDepth: Int) {
    private val remaining = LongArray(maxDepth)
    private var depth = 0
    private var position = 0
    private var isTagged = false
    private var isMalformed = false
    private var isTooDeep = false

    fun scan(): Nesting {
        while (!isMalformed && !isTooDeep && position < bytes.size) item()
        isMalformed = isMalformed || isTagged || depth > 0
        if (isTooDeep) return Nesting.TOO_DEEP
        return Nesting.MALFORMED.takeIf { isMalformed } ?: Nesting.WITHIN
    }

    private fun item() {
        val initial = read()
        val isAfterTag = isTagged
        val major = initial ushr MAJOR_SHIFT
        val info = initial and INFO_MASK
        isTagged = major == TAG
        when (major) {
            UNSIGNED, NEGATIVE -> scalar(info)
            BYTES, TEXT -> string(major, info)
            ARRAY -> container(info, factor = 1)
            MAP -> container(info, factor = 2)
            TAG -> argument(info)
            SIMPLE -> simple(info, isAfterTag)
        }
    }

    private fun scalar(info: Int) {
        argument(info)
        done()
    }

    private fun simple(info: Int, isAfterTag: Boolean) {
        val isBreak = info == INDEFINITE_INFO
        if (isBreak) close(isAfterTag)
        if (!isBreak) scalar(info)
    }

    private fun string(major: Int, info: Int) {
        val isChunked = info == INDEFINITE_INFO
        if (isChunked) chunks(major)
        if (!isChunked) skip(argument(info))
        done()
    }

    private fun chunks(major: Int) {
        var isOpen = true
        while (isOpen && !isMalformed) {
            val initial = read()
            val info = initial and INFO_MASK
            val isChunk = initial ushr MAJOR_SHIFT == major && info != INDEFINITE_INFO
            isOpen = initial != BREAK
            val isStray = isOpen && !isChunk
            isMalformed = isMalformed || isStray
            if (isOpen && isChunk) skip(argument(info))
        }
    }

    private fun container(info: Int, factor: Int) {
        val isIndefinite = info == INDEFINITE_INFO
        val count = INDEFINITE.takeIf { isIndefinite } ?: argument(info)
        val isFitting = isIndefinite || count in 0..bytes.size.toLong() - position
        isMalformed = isMalformed || !isFitting
        val items = INDEFINITE.takeIf { isIndefinite } ?: count * factor
        open(items)
    }

    private fun open(items: Long) {
        isTooDeep = isTooDeep || depth == maxDepth
        val isPushed = !isTooDeep && items != 0L
        if (isPushed) {
            remaining[depth] = items
            depth += 1
        }
        if (items == 0L) done()
    }

    private fun close(isAfterTag: Boolean) {
        val isClosing = depth > 0 && remaining[depth - 1] == INDEFINITE && !isAfterTag
        isMalformed = isMalformed || !isClosing
        if (isClosing) {
            depth -= 1
            done()
        }
    }

    private fun done() {
        var isCounting = true
        while (isCounting && depth > 0) {
            val left = remaining[depth - 1]
            isCounting = left == 1L
            if (left != INDEFINITE) remaining[depth - 1] = left - 1
            if (isCounting) depth -= 1
        }
    }

    private fun argument(info: Int): Long {
        if (info < ONE_BYTE) return info.toLong()
        val width = WIDTHS.getOrNull(info - ONE_BYTE)
        isMalformed = isMalformed || width == null
        var value = 0L
        repeat(width ?: 0) { value = value shl Byte.SIZE_BITS or read().toLong() }
        return value
    }

    private fun skip(length: Long) {
        val isFitting = length in 0..bytes.size.toLong() - position
        isMalformed = isMalformed || !isFitting
        if (isFitting) position += length.toInt()
    }

    private fun read(): Int {
        val isAvailable = position < bytes.size
        isMalformed = isMalformed || !isAvailable
        val byte = bytes.getOrNull(position) ?: 0
        position += 1
        return byte.toInt() and BYTE_MASK
    }

    private companion object {
        const val MAJOR_SHIFT: Int = 5
        const val INFO_MASK: Int = 0x1F
        const val BYTE_MASK: Int = 0xFF
        const val BREAK: Int = 0xFF
        const val ONE_BYTE: Int = 24
        const val INDEFINITE_INFO: Int = 31
        const val INDEFINITE: Long = -1L
        const val UNSIGNED: Int = 0
        const val NEGATIVE: Int = 1
        const val BYTES: Int = 2
        const val TEXT: Int = 3
        const val ARRAY: Int = 4
        const val MAP: Int = 5
        const val TAG: Int = 6
        const val SIMPLE: Int = 7
        val WIDTHS: IntArray = intArrayOf(1, 2, 4, 8)
    }
}
