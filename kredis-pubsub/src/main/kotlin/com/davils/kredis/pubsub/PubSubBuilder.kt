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

package com.davils.kredis.pubsub

import com.davils.knot.failure.FailureHandler
import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.kontinuity.core.backoff.Backoff
import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Decides how a [PubSub] buffers the messages of its subscribers, how it opens its subscriber connection again and
 * where it reports what it does. Every report is free of channels, patterns and payloads.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class PubSubBuilder internal constructor() : ValidatingBuilder<PubSubConfiguration>() {
    override val subject: String get() = "pub/sub"

    /**
     * How many messages a subscriber that falls behind keeps, from 1 to [MAX_BUFFER_CAPACITY]; 1024 by default.
     *
     * @since 1.0.0
     */
    public var bufferCapacity: Int = DEFAULT_BUFFER_CAPACITY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Which message is dropped when the buffer of a subscriber is full; [Overflow.DropOldest] by default.
     *
     * @since 1.0.0
     */
    public var overflow: Overflow = Overflow.DropOldest
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the Pub/Sub waits before it opens its subscriber connection again, after a failed attempt and after
     * the connection broke; an exponential backoff from 100 milliseconds to ten seconds with equal jitter by default.
     * A backoff that never waits is refused.
     *
     * @since 1.0.0
     */
    public var backoff: Backoff = DEFAULT_BACKOFF
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the Pub/Sub are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus [PubSubEvent]s are published on under [PubSubEvent.TOPIC], or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the Pub/Sub writes to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.pubsub`: active subscriptions and the close at `Info`, failures of the connection at `Warn` and
     * unexpected failures of the background work at `Error`. A record never names a channel, a pattern or a payload and
     * needs no event bus. A logger must not block; one that throws never breaks the Pub/Sub.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The failure handler of Knot that receives the unexpected failures of the coroutine that keeps the subscriptions,
     * from the origin `redis-pubsub-subscriptions`, or `null` to only log them, the default. The subscriptions are
     * opened again after such a failure. An expected failure, such as a broken connection, never goes there. The
     * handler gets the exception as it was thrown, whose message may hold what foreign code put into it. The Pub/Sub
     * never closes the handler.
     *
     * @since 2.0.0
     */
    public var failures: FailureHandler? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): PubSubConfiguration = PubSubConfiguration(this)

    /**
     * The defaults and limits of a Pub/Sub.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How many messages a subscriber keeps unless another capacity is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_BUFFER_CAPACITY: Int = 1_024

        /**
         * The largest buffer of a subscriber.
         *
         * @since 1.0.0
         */
        public const val MAX_BUFFER_CAPACITY: Int = 65_536

        /**
         * How long the Pub/Sub waits before a reconnect unless another backoff is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BACKOFF: Backoff = exponential(
            initial = 100.milliseconds,
            maximum = 10.seconds,
        ).jittered(Jitter.Equal)
    }
}
