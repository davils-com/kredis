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

package com.davils.kredis.serialization.json.internal

internal class Selectors private constructor(private val expression: String) {
    private var state = OUTSIDE
    private var quote = SINGLE
    private var isEscaped = false
    private var isNamed = true

    private fun scan(): Boolean {
        expression.forEach(::step)
        return isNamed && state == OUTSIDE
    }

    private fun step(character: Char) {
        when (state) {
            OUTSIDE -> if (character == OPEN) state = OPENED
            OPENED -> opened(character)
            QUOTED -> quoted(character)
            CLOSING -> closing(character)
        }
    }

    private fun opened(character: Char) {
        isNamed = isNamed && (character == SINGLE || character == DOUBLE)
        quote = character
        state = QUOTED
    }

    private fun quoted(character: Char) {
        val isEnd = character == quote && !isEscaped
        isEscaped = !isEscaped && character == ESCAPE
        if (isEnd) state = CLOSING
    }

    private fun closing(character: Char) {
        isNamed = isNamed && character == CLOSE
        state = OUTSIDE
    }

    companion object {
        private const val OUTSIDE: Int = 0
        private const val OPENED: Int = 1
        private const val QUOTED: Int = 2
        private const val CLOSING: Int = 3
        private const val OPEN: Char = '['
        private const val CLOSE: Char = ']'
        private const val SINGLE: Char = '\''
        private const val DOUBLE: Char = '"'
        private const val ESCAPE: Char = '\\'

        fun isNamesOnly(expression: String): Boolean = Selectors(expression).scan()
    }
}
