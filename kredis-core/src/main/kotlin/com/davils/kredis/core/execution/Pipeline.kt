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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety

/**
 * Collects the commands of a pipeline or a transaction, which are written together and answered in order.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class Pipeline internal constructor() {
    private val collected = mutableListOf<Queued<*>>()

    internal val queued: List<Queued<*>> get() = collected.toList()

    internal val safety: Safety
        get() = collected.fold(Safety.ReadOnly) { lowest, entry -> minOf(a = lowest, b = entry.command.safety) }

    /**
     * Queues [command].
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the handle its result is read from once the batch ran.
     * @since 1.0.0
     */
    public fun <R> queue(command: Command<R>): Queued<R> {
        val entry = Queued(command)
        collected += entry
        return entry
    }
}
