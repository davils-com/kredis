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

package com.davils.kredis.sentinel

import com.davils.knot.shutdown.ShutdownPlanBuilder
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.drainedAndClosed
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_NAME: String = "redis-sentinel"

/**
 * Lets the calls on the current primary of [sentinel] finish in the drain phase of the shutdown, for at most
 * [drainTimeout], and closes the clients of the primary and of the sentinels in the release phase.
 *
 * @param sentinel the client that follows the primary through the sentinels.
 * @param drainTimeout how long the calls in flight may take to finish; five seconds by default, cut to the time the
 *   shutdown still has.
 * @param name the prefix of the names of the two tasks, `redis-sentinel` by default; it must be unique in the
 *   shutdown.
 * @throws IllegalArgumentException if [drainTimeout] is negative or not finite.
 * @since 2.0.0
 */
public fun ShutdownPlanBuilder<*>.redis(
    sentinel: Sentinel,
    drainTimeout: Duration = 5.seconds,
    name: String = DEFAULT_NAME,
) {
    drainedAndClosed(name = name, drainTimeout = drainTimeout, drain = sentinel::drain, close = sentinel::close)
}
