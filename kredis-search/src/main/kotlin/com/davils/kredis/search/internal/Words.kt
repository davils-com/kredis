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

package com.davils.kredis.search.internal

import com.davils.kredis.search.Limits

internal object Words {
    private const val UNDERSCORE: Char = '_'

    fun isField(text: String): Boolean =
        text.length in 1..Limits.MAX_FIELD_LENGTH && text.all { character -> isFieldCharacter(character) }

    fun isName(text: String): Boolean {
        val isPlain = text.none { character -> character.isWhitespace() || character.isISOControl() }
        return text.length in 1..Limits.MAX_NAME_LENGTH && isPlain && isWellFormed(text)
    }

    fun isTerm(text: String): Boolean = text.length in 1..Limits.MAX_TERM_LENGTH && isWellFormed(text)

    fun isWord(text: String): Boolean = text.isNotEmpty() && isWellFormed(text)

    fun isWellFormed(text: String): Boolean {
        val bytes = text.encodeToByteArray()
        return bytes.decodeToString() == text
    }

    private fun isFieldCharacter(character: Char): Boolean = character.isLetterOrDigit() || character == UNDERSCORE
}
