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

package com.davils.kredis.cache.internal

import com.davils.kredis.cache.Limits

internal object Names {
    private const val HYPHEN: Char = '-'
    private val extra: Set<Char> = setOf('.', '_', HYPHEN)

    fun isName(name: String): Boolean {
        val isShaped = name.length in 1..Limits.MAX_NAME_LENGTH && name.first().isLowerAlphanumeric()
        return isShaped && name.all { character -> character.isLowerAlphanumeric() || character in extra }
    }

    fun isTenant(name: String): Boolean {
        val isShaped = name.length in 1..Limits.MAX_TENANT_LENGTH && name.first() != '.'
        return isShaped && name.all { character -> character.isAsciiAlphanumeric() || character in extra }
    }

    fun isId(id: String): Boolean {
        val isShaped = id.length in 1..Limits.MAX_ID_LENGTH && id.none(Char::isISOControl)
        return isShaped && isWellFormed(id)
    }

    private fun isWellFormed(text: String): Boolean {
        val bytes = text.encodeToByteArray()
        return bytes.decodeToString() == text
    }

    private fun Char.isLowerAlphanumeric(): Boolean = this in 'a'..'z' || this in '0'..'9'

    private fun Char.isAsciiAlphanumeric(): Boolean = isLowerAlphanumeric() || this in 'A'..'Z'
}
