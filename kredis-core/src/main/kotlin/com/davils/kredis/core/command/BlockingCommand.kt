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

package com.davils.kredis.core.command

import kotlin.time.Duration

/**
 * A command that may block its connection until the server has something to answer, such as `BLPOP` or `XREAD
 * BLOCK`. It runs only where it has a connection of its own, inside an exclusive scope.
 *
 * @param R the type of the decoded reply.
 * @property command the command.
 * @property timeout how long the server blocks at most, or `null` for an unlimited block; the client waits this long
 *   on top of its command timeout.
 * @since 1.0.0
 */
public class BlockingCommand<out R>(public val command: Command<R>, public val timeout: Duration?) {
    override fun equals(other: Any?): Boolean =
        other is BlockingCommand<*> && other.command === command && other.timeout == timeout

    override fun hashCode(): Int = command.hashCode() * HASH_FACTOR + timeout.hashCode()

    override fun toString(): String = "BlockingCommand(${command.label}, timeout=${timeout ?: "unlimited"})"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
