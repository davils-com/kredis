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

package com.davils.kredis.core.execution

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

/**
 * A connection of the pool lent to one block, for blocking commands and for commands that must run one after the
 * other on the same connection. Every command waits for the command timeout of the client, a blocking one for its own
 * timeout on top. A command that changes the state of the connection, such as `SELECT` or `CLIENT`, makes the
 * connection go back closed instead of into the pool. The scope ends with its block; a call after that fails with
 * [UnsupportedReason.ScopeEnded].
 *
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class Exclusive internal constructor(private val scoped: Scoped) : BlockingCommands {
    private val active = AtomicBoolean(true)

    private val dirty = AtomicBoolean(false)

    private val completed = AtomicBoolean(false)

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = ran(command, Duration.ZERO)

    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val timeout = command.timeout ?: Duration.INFINITE
        return ran(command.command, timeout)
    }

    internal fun complete() {
        completed.store(true)
    }

    internal fun end(): Boolean {
        active.store(false)
        return completed.load() && !dirty.load() && scoped.connection.outstanding == 0
    }

    private suspend fun <R> ran(command: Command<R>, extra: Duration): Outcome<R, ClientFailure> {
        if (!active.load()) return Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.ScopeEnded))
        if (command.name.uppercase() in STATEFUL) dirty.store(true)
        return scoped.run(command, extra)
    }

    internal companion object {
        val STATEFUL: Set<String> = setOf(
            "SELECT", "MULTI", "EXEC", "DISCARD", "WATCH", "SUBSCRIBE", "PSUBSCRIBE", "SSUBSCRIBE", "CLIENT", "RESET",
            "HELLO", "AUTH", "MONITOR", "READONLY", "READWRITE", "ASKING", "QUIT",
        )
    }
}
