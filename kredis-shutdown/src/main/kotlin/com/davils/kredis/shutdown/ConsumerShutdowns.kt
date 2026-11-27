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
package com.davils.kredis.shutdown

import com.davils.knot.shutdown.ShutdownPlanBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_NAME: String = "redis-consumer"

/**
 * Cancels [consumer] in the stop phase of the shutdown and waits for it to end, at most [stopTimeout] and never longer
 * than the task still has, less a second; the task fails when the coroutine does not end in time. Meant for the
 * coroutine that collects `Queue.consume()` of `kredis-patterns` or holds a leader election: a delivery it did not
 * acknowledge stays pending and is delivered again once its claim ran out, and a leadership ends.
 *
 * @param consumer the coroutine.
 * @param stopTimeout how long the coroutine may take to end; ten seconds by default.
 * @param name the name of the task, `redis-consumer` by default; it must be unique in the shutdown.
 * @throws IllegalArgumentException if [stopTimeout] is negative or not finite.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.consumer(
    consumer: Job,
    stopTimeout: Duration = 10.seconds,
    name: String = DEFAULT_NAME,
) {
    requireBounded(stopTimeout)
    stop {
        task(name) {
            timeout = stopTimeout + margin
            action {
                val budget = minOf(a = stopTimeout, b = remaining - margin).coerceAtLeast(Duration.ZERO)
                val ended = withTimeoutOrNull(budget) { consumer.cancelAndJoin() }
                checkNotNull(ended) { "The consumer did not end within $budget" }
            }
        }
    }
}
