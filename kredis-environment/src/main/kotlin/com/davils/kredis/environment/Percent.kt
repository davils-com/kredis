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

internal object Percent {
    private const val MARK: Char = '%'
    private const val RADIX: Int = 16
    private const val WIDTH: Int = 2

    fun decoded(text: String): String? {
        val bytes = ArrayList<Byte>(text.length)
        var index = 0
        var isValid = true
        while (isValid && index < text.length) {
            val next = text.indexOf(MARK, startIndex = index).takeIf { found -> found >= 0 } ?: text.length
            val plain = text.substring(startIndex = index, endIndex = next).encodeToByteArray()
            bytes += plain.asList()
            val code = byteAt(text, next)
            isValid = next == text.length || code != null
            code?.let { value -> bytes += value }
            index = next + 1 + WIDTH
        }
        val decoded = bytes.toByteArray().decodeToString()
        return decoded.takeIf { isValid }
    }

    private fun byteAt(text: String, mark: Int): Byte? {
        val high = text.getOrNull(mark + 1)?.digitToIntOrNull(RADIX)
        val low = text.getOrNull(mark + WIDTH)?.digitToIntOrNull(RADIX)
        if (high == null || low == null) return null
        return (high * RADIX + low).toByte()
    }
}
