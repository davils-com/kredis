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

package com.davils.kredis.core.internal.validation

import com.davils.kontinuity.core.InstanceName
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.ViolationCodes
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.internal.execution.Refusals
import kotlin.reflect.KProperty
import kotlin.time.Duration

private const val FIRST_NAME_CHARACTER: Char = '!'
private const val LAST_NAME_CHARACTER: Char = '~'
private const val SETUP_RULE: String = "must not be sent by Kredis itself, change the state of a connection in a way " +
    "Kredis cannot follow, block or exceed the limits"

internal fun ValidationScope.positive(property: KProperty<*>, duration: Duration) {
    if (duration.isPositive() && duration.isFinite()) return
    fail(property, "must be positive and finite", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.within(property: KProperty<*>, value: Int, range: IntRange) {
    if (value in range) return
    fail(property, "must be between ${range.first} and ${range.last}", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.identifier(property: KProperty<*>, name: String, maxLength: Int) {
    if (name.length <= maxLength && InstanceName.ofOrNull(name) != null) return
    fail(
        property,
        "must be 1 to $maxLength lower case letters, digits, hyphens and underscores in parts joined by dots, " +
            "each part starting with a letter",
        ViolationCodes.INVALID_NAME,
    )
}

internal fun ValidationScope.clientName(property: KProperty<*>, name: String, maxLength: Int) {
    if (isClientName(name, maxLength)) return
    fail(property, "must be 1 to $maxLength printable ASCII characters without spaces", ViolationCodes.INVALID_NAME)
}

internal fun isClientName(name: String, maxLength: Int): Boolean =
    name.length in 1..maxLength && name.all { character -> character in FIRST_NAME_CHARACTER..LAST_NAME_CHARACTER }

internal fun ValidationScope.setup(property: KProperty<*>, commands: List<Command<*>>, total: Int = commands.size) {
    if (total > Limits.MAX_SETUP_COMMANDS) {
        fail(property, "must hold at most ${Limits.MAX_SETUP_COMMANDS} commands", ViolationCodes.INVALID_SIZE)
    }
    each(property, commands) { command ->
        if (Refusals.isRefusedInSetup(command)) fail(SETUP_RULE, ViolationCodes.INVALID_SETUP)
    }
}
