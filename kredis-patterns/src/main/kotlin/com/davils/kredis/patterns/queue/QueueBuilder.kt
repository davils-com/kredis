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

package com.davils.kredis.patterns.queue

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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Describes a [Queue]: its name, the consumer group and the consumer that reads it, how it reads, when an entry is
 * delivered again and when it becomes a dead letter. A [name] and a [consumer] are required. No report
 * carries a payload.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class QueueBuilder internal constructor() : ValidatingBuilder<QueueConfiguration>() {
    override val subject: String get() = "queue"

    /**
     * The name of the queue, the same for every producer and consumer; required. 1 to
     * [com.davils.kredis.patterns.Limits.MAX_NAME_LENGTH] characters of well-formed text without whitespace and
     * without braces, so that the stream and its dead letters share one slot of a cluster.
     *
     * @since 1.0.0
     */
    public var name: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of this consumer within its group, unique per process; required. 1 to
     * [com.davils.kredis.patterns.Limits.MAX_NAME_LENGTH] characters of well-formed text without whitespace.
     *
     * @since 1.0.0
     */
    public var consumer: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The consumer group that shares the entries among its consumers; `workers` by default.
     *
     * @since 1.0.0
     */
    public var group: String = DEFAULT_GROUP
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The prefix of the keys of the queue; `kredis:queue:` by default. 1 to
     * [com.davils.kredis.patterns.Limits.MAX_PREFIX_LENGTH] characters without braces.
     *
     * @since 1.0.0
     */
    public var prefix: String = DEFAULT_PREFIX
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many entries a consumer reads or reclaims at once, from 1 to
     * [com.davils.kredis.patterns.Limits.MAX_BATCH_SIZE]; 16 by default. The entries of a batch are handed on one at
     * a time, as the collector asks for them, and only within the first half of [visibilityTimeout] after they were
     * read, so the collector keeps at least half of it to finish an entry. An entry the collector did not take in
     * time is left pending, is delivered again once its visibility timeout passed and counts as one delivery towards
     * [maxDeliveries]; a collector slower than half the visibility timeout per batch should read smaller batches.
     *
     * @since 1.0.0
     */
    public var batchSize: Long = DEFAULT_BATCH_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a read waits for new entries before the consumer looks for stale ones again; five seconds by default.
     *
     * @since 1.0.0
     */
    public var blockTimeout: Duration = DEFAULT_BLOCK_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a delivered entry may stay unacknowledged before it is delivered again, longer than [blockTimeout];
     * 30 seconds by default.
     *
     * @since 1.0.0
     */
    public var visibilityTimeout: Duration = DEFAULT_VISIBILITY_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often an entry is delivered at most before it becomes a dead letter, from 1 to
     * [com.davils.kredis.patterns.Limits.MAX_DELIVERIES]; 5 by default.
     *
     * @since 1.0.0
     */
    public var maxDeliveries: Long = DEFAULT_MAX_DELIVERIES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * About how many entries the stream keeps at most, trimmed with every append, or `null` to keep every entry, the
     * default.
     *
     * @since 1.0.0
     */
    public var maxLength: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a consumer waits before it reads again after a failure; an exponential backoff from 100 milliseconds
     * to ten seconds with equal jitter by default. A backoff that never waits is refused.
     *
     * @since 1.0.0
     */
    public var backoff: Backoff = DEFAULT_BACKOFF
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The source of time the age of the entries of a batch is measured with; the monotonic source by default.
     *
     * @since 1.0.0
     */
    public var timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the queue are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus the events of the queue are published on, or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the queue writes to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.patterns`: an interrupted consumer and a dead letter at `Warn` and unexpected failures of a consumer at
     * `Error`. A record names the queue, never a payload, and needs no event bus. A logger must not block; one that
     * throws never breaks the queue.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The failure handler of Knot that receives the unexpected failures of a consumer, from the origin
     * `redis-patterns-consumer`, or `null` to only log them, the default. A codec that throws counts as one, besides
     * the dead letter; a failure that ends the consumer reaches its collector as well. An expected failure, such as a
     * broken connection, never goes there. The handler gets the exception as it was thrown, whose message may hold a
     * part of the payload. The queue never closes the handler.
     *
     * @since 2.0.0
     */
    public var failures: FailureHandler? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): QueueConfiguration = QueueConfiguration(this)

    /**
     * The defaults of a queue.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The consumer group unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_GROUP: String = "workers"

        /**
         * The prefix of the keys unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PREFIX: String = "kredis:queue:"

        /**
         * The batch unless another size is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_BATCH_SIZE: Long = 16

        /**
         * The deliveries of an entry unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_DELIVERIES: Long = 5

        /**
         * The block timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BLOCK_TIMEOUT: Duration = 5.seconds

        /**
         * The visibility timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_VISIBILITY_TIMEOUT: Duration = 30.seconds

        /**
         * The backoff of a consumer unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BACKOFF: Backoff = exponential(initial = 100.milliseconds, maximum = 10.seconds)
            .jittered(Jitter.Equal)
    }
}
