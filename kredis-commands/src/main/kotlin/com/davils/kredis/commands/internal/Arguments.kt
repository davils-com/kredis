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

package com.davils.kredis.commands.internal

import com.davils.kredis.commands.Condition
import com.davils.kredis.commands.ExpireCondition
import com.davils.kredis.commands.Expiry
import com.davils.kredis.commands.Pattern
import com.davils.kredis.core.command.CommandBuilder

private const val MATCH: String = "MATCH"
private const val COUNT: String = "COUNT"

internal fun CommandBuilder.flag(token: String, isSet: Boolean) {
    if (!isSet) return
    token(token)
}

internal fun CommandBuilder.condition(condition: Condition) {
    tokenOf(condition)?.let { present -> token(present) }
}

internal fun CommandBuilder.condition(condition: ExpireCondition) {
    tokenOf(condition)?.let { present -> token(present) }
}

internal fun CommandBuilder.expiring(expiry: Expiry, relative: String, absolute: String) {
    when (expiry) {
        is Expiry.In -> {
            token(relative)
            number(expiry.duration.inWholeMilliseconds)
        }

        is Expiry.At -> {
            token(absolute)
            number(expiry.instant.toEpochMilliseconds())
        }
    }
}

internal fun CommandBuilder.matching(pattern: Pattern) {
    token(MATCH)
    bytes(pattern.bytes)
}

internal fun CommandBuilder.counted(count: Long) {
    token(COUNT)
    number(count)
}

internal fun millisecondsOf(expiry: Expiry): Long = when (expiry) {
    is Expiry.In -> expiry.duration.inWholeMilliseconds
    is Expiry.At -> expiry.instant.toEpochMilliseconds()
}

private fun tokenOf(condition: Condition): String? = when (condition) {
    Condition.Always -> null
    Condition.IfAbsent -> "NX"
    Condition.IfPresent -> "XX"
}

private fun tokenOf(condition: ExpireCondition): String? = when (condition) {
    ExpireCondition.Always -> null
    ExpireCondition.IfNoExpiry -> "NX"
    ExpireCondition.IfExpiring -> "XX"
    ExpireCondition.IfLater -> "GT"
    ExpireCondition.IfEarlier -> "LT"
}
