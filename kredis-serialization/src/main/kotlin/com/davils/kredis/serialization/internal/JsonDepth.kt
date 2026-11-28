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

internal class JsonDepth private constructor(private val text: String, private val isCommented: Boolean) {
    private var depth = 0
    private var deepest = 0
    private var isQuoted = false
    private var isEscaped = false

    private fun scan(): Int {
        var index = 0
        while (index < text.length) {
            val end = commentEnd(index).takeIf { isCommented && !isQuoted }
            if (end == null) step(text[index])
            index = end ?: index + 1
        }
        return deepest
    }

    private fun step(character: Char) {
        val isQuote = character == QUOTE && !isEscaped
        isEscaped = isQuoted && !isEscaped && character == ESCAPE
        if (isQuote) isQuoted = !isQuoted
        if (!isQuoted && character in openers) depth += 1
        if (!isQuoted && character in closers) depth -= 1
        deepest = deepest.coerceAtLeast(depth)
    }

    private fun commentEnd(index: Int): Int? {
        val opening = text.getOrNull(index + 1).takeIf { text[index] == SLASH }
        val isLine = opening == SLASH
        if (!isLine && opening != STAR) return null
        val close = LINE_END.takeIf { isLine } ?: BLOCK_END
        val found = text.indexOf(close, startIndex = index + OPENING)
        return text.length.takeIf { found < 0 } ?: found + close.length
    }

    companion object {
        private const val QUOTE: Char = '"'
        private const val ESCAPE: Char = '\\'
        private const val SLASH: Char = '/'
        private const val STAR: Char = '*'
        private const val LINE_END: String = "\n"
        private const val BLOCK_END: String = "*/"
        private const val OPENING: Int = 2
        private val openers: Set<Char> = setOf('[', '{')
        private val closers: Set<Char> = setOf(']', '}')

        fun isWithin(text: String, maxDepth: Int, isCommented: Boolean): Boolean =
            JsonDepth(text = text, isCommented = isCommented).scan() <= maxDepth
    }
}
