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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.core.execution

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * A command queued in a pipeline or a transaction, whose result is settled once the batch ran. It may be read from
 * any coroutine. The public constructor is for the modules of Kredis that queue commands of their own.
 *
 * @param R the type of the decoded reply.
 * @property command the command.
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class Queued<R> @DavilsInternal constructor(public val command: Command<R>) {
    private val settled = AtomicReference<Outcome<R, ClientFailure>?>(null)

    /**
     * The result of the command; `ClientFailure.Unsupported` with [UnsupportedReason.NotExecuted] until the batch ran.
     *
     * @since 1.0.0
     */
    public val result: Outcome<R, ClientFailure>
        get() = settled.load() ?: Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NotExecuted))

    /**
     * Settles the result of the command, for the modules of Kredis that run the batch themselves; a later call
     * replaces an earlier one.
     *
     * @param result the result.
     * @since 1.0.0
     */
    @DavilsInternal
    public fun settle(result: Outcome<R, ClientFailure>) {
        settled.store(result)
    }

    internal fun failWith(failure: ClientFailure) {
        settle(Outcome.Failure(failure))
    }

    override fun toString(): String = "Queued(${command.label})"
}
