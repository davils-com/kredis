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

package com.davils.kredis.core.internal.execution

import com.davils.kredis.core.command.Command

internal object Statefulness {
    private const val CLIENT: String = "CLIENT"

    private val untracked: Set<String> = setOf(
        "SELECT",
        "MULTI",
        "EXEC",
        "DISCARD",
        "WATCH",
        "UNWATCH",
        "SUBSCRIBE",
        "PSUBSCRIBE",
        "SSUBSCRIBE",
        "UNSUBSCRIBE",
        "PUNSUBSCRIBE",
        "SUNSUBSCRIBE",
        "RESET",
        "HELLO",
        "AUTH",
        "MONITOR",
        "ASKING",
        "QUIT",
    )

    private val stateful: Set<String> = untracked + setOf("READONLY", "READWRITE")

    private val untrackedOfClient: Set<String> = setOf(
        "SETNAME",
        "SETINFO",
        "TRACKING",
        "CACHING",
        "REPLY",
    )

    private val statefulOfClient: Set<String> = untrackedOfClient + setOf("NO-EVICT", "NO-TOUCH")

    fun isStateful(command: Command<*>): Boolean =
        isNamed(command = command, names = stateful, subcommands = statefulOfClient)

    fun isUntracked(command: Command<*>): Boolean =
        isNamed(command = command, names = untracked, subcommands = untrackedOfClient)

    private fun isNamed(command: Command<*>, names: Set<String>, subcommands: Set<String>): Boolean {
        val name = command.name.uppercase()
        if (name != CLIENT) return name in names
        val subcommand = command.subcommand?.uppercase()
        return subcommand == null || subcommand in subcommands
    }
}
