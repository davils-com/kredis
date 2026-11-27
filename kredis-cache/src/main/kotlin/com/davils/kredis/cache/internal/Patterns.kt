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

internal object Patterns {
    private const val ESCAPE: Char = '\\'
    private const val ANY: String = "*"
    private const val SPECIAL: String = "*?[]^-\\"

    fun startingWith(prefix: String): String = prefix.map(::escaped).joinToString("") + ANY

    private fun escaped(character: Char): String {
        if (character !in SPECIAL) return character.toString()
        return "$ESCAPE$character"
    }
}
