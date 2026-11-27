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
import com.davils.kredis.core.Client
import com.davils.kredis.pubsub.PubSub
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DRAIN_SUFFIX: String = "-drain"
private const val CLOSE_SUFFIX: String = "-close"
private const val DEFAULT_CLIENT_NAME: String = "redis"
private const val DEFAULT_PUB_SUB_NAME: String = "redis-pubsub"
private const val DEFAULT_CONSUMER_NAME: String = "redis-consumer"
private val drainMargin: Duration = 1.seconds

/**
 * Lets the calls of [client] finish in the drain phase of the shutdown, for at most [drainTimeout], and closes the
 * client in the release phase, so every connection of it is closed after the parts of the application that use it
 * stopped. Calls still running when the client closes fail with `ClientFailure.Closed`. Closing a client that is
 * closed already does nothing.
 *
 * @param client the client.
 * @param drainTimeout how long the calls in flight may take to finish; five seconds by default, cut to the time the
 *   shutdown still has.
 * @param name the prefix of the names of the two tasks, `redis` by default; it must be unique in the shutdown.
 * @throws IllegalArgumentException if [drainTimeout] is negative or not finite.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.redis(
    client: Client,
    drainTimeout: Duration = 5.seconds,
    name: String = DEFAULT_CLIENT_NAME,
) {
    require(!drainTimeout.isNegative() && drainTimeout.isFinite()) { "A drain timeout is finite and not negative" }
    drain {
        task(name + DRAIN_SUFFIX) {
            timeout = drainTimeout + drainMargin
            action {
                val budget = minOf(a = drainTimeout, b = remaining - drainMargin)
                client.drain(budget.coerceAtLeast(Duration.ZERO))
            }
        }
    }
    release {
        task(name + CLOSE_SUFFIX) { action { client.close() } }
    }
}

/**
 * Closes [pubSub] in the stop phase of the shutdown, so no message reaches the application while it stops; every flow
 * of the subscriptions completes. Closing a closed Pub/Sub does nothing.
 *
 * @param pubSub the Pub/Sub.
 * @param name the name of the task, `redis-pubsub` by default; it must be unique in the shutdown.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.redis(pubSub: PubSub, name: String = DEFAULT_PUB_SUB_NAME) {
    stop {
        task(name) { action { pubSub.close() } }
    }
}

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
    name: String = DEFAULT_CONSUMER_NAME,
) {
    require(!stopTimeout.isNegative() && stopTimeout.isFinite()) { "A stop timeout is finite and not negative" }
    stop {
        task(name) {
            timeout = stopTimeout + drainMargin
            action {
                val budget = minOf(a = stopTimeout, b = remaining - drainMargin).coerceAtLeast(Duration.ZERO)
                val ended = withTimeoutOrNull(budget) { consumer.cancelAndJoin() }
                checkNotNull(ended) { "The consumer did not end within $budget" }
            }
        }
    }
}
