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

package com.davils.kredis.environment

import com.davils.krypt.core.SecretText
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal object Percent {
    private const val MARK: Char = '%'
    private const val RADIX: Int = 16
    private const val WIDTH: Int = 2
    private const val LAST_ASCII: Char = '\u007F'
    private const val NOTHING: Char = '\u0000'

    fun decoded(text: String): String? = bytesOf(text)?.let(::textOf)

    fun secret(text: String): SecretText? = bytesOf(text)?.let(::secretOf)

    private fun textOf(bytes: ByteArray): String {
        val text = bytes.decodeToString()
        bytes.fill(0)
        return text
    }

    private fun secretOf(bytes: ByteArray): SecretText {
        val decoder = Charsets.UTF_8.newDecoder()
        decoder.onMalformedInput(CodingErrorAction.REPLACE)
        decoder.onUnmappableCharacter(CodingErrorAction.REPLACE)
        val buffer = decoder.decode(ByteBuffer.wrap(bytes))
        val chars = CharArray(buffer.remaining())
        buffer.get(chars)
        buffer.array().fill(NOTHING)
        bytes.fill(0)
        return SecretText.adopt(chars)
    }

    private fun bytesOf(text: String): ByteArray? {
        val bytes = ByteArray(text.length)
        var size = 0
        var index = 0
        var isValid = text.all { character -> character <= LAST_ASCII }
        while (isValid && index < text.length) {
            val character = text[index]
            val isMark = character == MARK
            val code = byteAt(text, index).takeIf { isMark }
            isValid = !isMark || code != null
            bytes[size] = code ?: character.code.toByte()
            size += 1
            index += (1 + WIDTH).takeIf { isMark } ?: 1
        }
        val decoded = bytes.copyOf(size)
        bytes.fill(0)
        if (isValid) return decoded
        decoded.fill(0)
        return null
    }

    private fun byteAt(text: String, mark: Int): Byte? {
        val high = text.getOrNull(mark + 1)?.digitToIntOrNull(RADIX)
        val low = text.getOrNull(mark + WIDTH)?.digitToIntOrNull(RADIX)
        if (high == null || low == null) return null
        return (high * RADIX + low).toByte()
    }
}
