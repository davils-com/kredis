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

internal object JsonDepth {
    private const val QUOTE: Char = '"'
    private const val ESCAPE: Char = '\\'
    private val openers: Set<Char> = setOf('[', '{')
    private val closers: Set<Char> = setOf(']', '}')

    fun isWithin(text: String, maxDepth: Int): Boolean {
        var depth = 0
        var deepest = 0
        var isQuoted = false
        var isEscaped = false
        for (character in text) {
            val isQuote = character == QUOTE && !isEscaped
            isEscaped = isQuoted && !isEscaped && character == ESCAPE
            if (isQuote) isQuoted = !isQuoted
            if (!isQuoted && character in openers) depth += 1
            if (!isQuoted && character in closers) depth -= 1
            deepest = deepest.coerceAtLeast(depth)
        }
        return deepest <= maxDepth
    }
}
