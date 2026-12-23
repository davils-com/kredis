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
package com.davils.kredis.core

import com.davils.knot.shutdown.ShutdownPlanBuilder
import com.davils.kore.core.annotation.DavilsInternal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DRAIN_SUFFIX: String = "-drain"
private const val CLOSE_SUFFIX: String = "-close"

internal val margin: Duration = 1.seconds

internal fun requireBounded(timeout: Duration) {
    require(!timeout.isNegative() && timeout.isFinite()) { "A timeout is finite and not negative" }
}

/**
 * Adds the two tasks that shut a client of Kredis down: [drain] in the drain phase and [close] in the release phase.
 * Shared by the modules of Kredis.
 *
 * @param name the prefix of the names of the tasks, `<name>-drain` and `<name>-close`.
 * @param drainTimeout how long [drain] may take, cut to the time the shutdown still has.
 * @param drain lets the calls in flight finish within the duration it gets.
 * @param close closes the client.
 * @throws IllegalArgumentException if [drainTimeout] is negative or not finite.
 * @since 2.0.0
 */
@DavilsInternal
public fun ShutdownPlanBuilder<*>.drainedAndClosed(
    name: String,
    drainTimeout: Duration,
    drain: suspend (Duration) -> Unit,
    close: () -> Unit,
) {
    requireBounded(drainTimeout)
    drain {
        task(name + DRAIN_SUFFIX) {
            timeout = drainTimeout + margin
            action {
                val budget = minOf(a = drainTimeout, b = remaining - margin)
                drain(budget.coerceAtLeast(Duration.ZERO))
            }
        }
    }
    release {
        task(name + CLOSE_SUFFIX) { action { close() } }
    }
}
