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

package com.davils.kredis.patterns.internal

import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.ViolationCodes
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal object Rules {
    private const val BRACES: String = "{}"

    private const val WITHOUT_BRACES: String = " without braces"

    val MINIMUM: Duration = 1.milliseconds

    fun ValidationScope.prefixed(property: KProperty<*>, prefix: String) {
        val isValid = prefix.length in 1..Limits.MAX_PREFIX_LENGTH && isBare(prefix) && isWellFormed(prefix)
        if (isValid) return
        fail(
            property,
            "must be 1 to ${Limits.MAX_PREFIX_LENGTH} characters of well-formed text without braces",
            ViolationCodes.INVALID_PREFIX,
        )
    }

    fun ValidationScope.named(property: KProperty<*>, name: String, isTag: Boolean = false) {
        val isSized = name.length in 1..Limits.MAX_NAME_LENGTH && name.none(Char::isWhitespace)
        if (isSized && isTagged(name, isTag) && isWellFormed(name)) return
        val braces = bracesOf(isTag)
        fail(
            property,
            "must be 1 to ${Limits.MAX_NAME_LENGTH} characters of well-formed text without whitespace$braces",
            ViolationCodes.INVALID_NAME,
        )
    }

    fun ValidationScope.keyed(property: KProperty<*>, key: String, code: ViolationCode, isTag: Boolean = false) {
        val isSized = key.length in 1..Limits.MAX_KEY_LENGTH
        if (isSized && isTagged(key, isTag) && isWellFormed(key)) return
        fail(property, "must be 1 to ${Limits.MAX_KEY_LENGTH} characters of well-formed text${bracesOf(isTag)}", code)
    }

    fun ValidationScope.lasting(property: KProperty<*>, duration: Duration, code: ViolationCode) {
        if (duration in MINIMUM..Limits.MAX_DURATION) return
        fail(property, "must be between $MINIMUM and ${Limits.MAX_DURATION}", code)
    }

    fun isWellFormed(text: String): Boolean {
        val bytes = text.encodeToByteArray()
        return bytes.decodeToString() == text
    }

    private fun isBare(text: String): Boolean = text.none { character -> character in BRACES }

    private fun isTagged(text: String, isTag: Boolean): Boolean = !isTag || isBare(text)

    private fun bracesOf(isTag: Boolean): String = WITHOUT_BRACES.takeIf { isTag }.orEmpty()

    fun ValidationScope.counted(property: KProperty<*>, count: Long, maximum: Long, code: ViolationCode) {
        if (count in 1..maximum) return
        fail(property, "must be between 1 and $maximum", code)
    }
}
