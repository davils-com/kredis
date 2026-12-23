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

package com.davils.kredis.cluster

import com.davils.knot.shutdown.ShutdownPlanBuilder
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.drainedAndClosed
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_NAME: String = "redis-cluster"

/**
 * Lets the calls on every node of [cluster] finish in the drain phase of the shutdown, for at most [drainTimeout], and
 * closes the cluster in the release phase.
 *
 * @param cluster the cluster.
 * @param drainTimeout how long the calls in flight may take to finish; five seconds by default, cut to the time the
 *   shutdown still has.
 * @param name the prefix of the names of the two tasks, `redis-cluster` by default; it must be unique in the shutdown.
 * @throws IllegalArgumentException if [drainTimeout] is negative or not finite.
 * @since 2.0.0
 */
public fun ShutdownPlanBuilder<*>.redis(
    cluster: Cluster,
    drainTimeout: Duration = 5.seconds,
    name: String = DEFAULT_NAME,
) {
    drainedAndClosed(name = name, drainTimeout = drainTimeout, drain = cluster::drain, close = cluster::close)
}
