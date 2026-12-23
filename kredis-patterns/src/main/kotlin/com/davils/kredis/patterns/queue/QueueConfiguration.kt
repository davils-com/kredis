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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.Rules.counted
import com.davils.kredis.patterns.internal.Rules.lasting
import com.davils.kredis.patterns.internal.Rules.named
import com.davils.kredis.patterns.internal.Rules.prefixed
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * A [Queue] as [QueueBuilder] describes it.
 *
 * @since 1.0.0
 */
public class QueueConfiguration internal constructor(builder: QueueBuilder) : Validatable {
    /**
     * The name of the queue.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * The name of this consumer.
     *
     * @since 1.0.0
     */
    public val consumer: String = builder.consumer

    /**
     * The consumer group.
     *
     * @since 1.0.0
     */
    public val group: String = builder.group

    /**
     * The prefix of the keys of the queue.
     *
     * @since 1.0.0
     */
    public val prefix: String = builder.prefix

    /**
     * How many entries a consumer reads or reclaims at once.
     *
     * @since 1.0.0
     */
    public val batchSize: Long = builder.batchSize

    /**
     * How long a read waits for new entries.
     *
     * @since 1.0.0
     */
    public val blockTimeout: Duration = builder.blockTimeout

    /**
     * How long a delivered entry may stay unacknowledged before it is delivered again.
     *
     * @since 1.0.0
     */
    public val visibilityTimeout: Duration = builder.visibilityTimeout

    /**
     * How often an entry is delivered at most before it becomes a dead letter.
     *
     * @since 1.0.0
     */
    public val maxDeliveries: Long = builder.maxDeliveries

    /**
     * About how many entries the stream keeps at most, or `null`.
     *
     * @since 1.0.0
     */
    public val maxLength: Long? = builder.maxLength

    /**
     * How long a consumer waits before it reads again after a failure.
     *
     * @since 1.0.0
     */
    public val backoff: Backoff = builder.backoff

    /**
     * The source of time.
     *
     * @since 1.0.0
     */
    public val timeSource: TimeSource.WithComparableMarks = builder.timeSource

    internal val handout: Duration get() = visibilityTimeout / HANDOUT_DIVISOR

    /**
     * The registry of the meters, or `null`.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry? = builder.meters

    /**
     * The bus of the events, or `null`.
     *
     * @since 1.0.0
     */
    public val events: EventBus? = builder.events

    /**
     * The logger the queue writes to.
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    /**
     * The handler of the unexpected failures of the background work, or `null`.
     *
     * @since 2.0.0
     */
    public val failures: FailureHandler? = builder.failures

    override fun ValidationScope.validate() {
        prefixed(::prefix, prefix)
        named(property = ::name, name = name, isTag = true)
        named(::consumer, consumer)
        named(::group, group)
        counted(
            property = ::batchSize,
            count = batchSize,
            maximum = Limits.MAX_BATCH_SIZE,
            code = ViolationCodes.INVALID_BATCH_SIZE,
        )
        counted(
            property = ::maxDeliveries,
            count = maxDeliveries,
            maximum = Limits.MAX_DELIVERIES,
            code = ViolationCodes.INVALID_MAX_DELIVERIES,
        )
        lasting(::blockTimeout, blockTimeout, ViolationCodes.INVALID_BLOCK_TIMEOUT)
        lasting(::visibilityTimeout, visibilityTimeout, ViolationCodes.INVALID_VISIBILITY_TIMEOUT)
        if (visibilityTimeout <= blockTimeout) {
            fail(
                ::visibilityTimeout,
                "must be longer than the block timeout",
                ViolationCodes.INVALID_VISIBILITY_TIMEOUT,
            )
        }
        if (!backoff.maximum.isPositive()) {
            fail(::backoff, "must wait before a consumer reads again", ViolationCodes.INVALID_BACKOFF)
        }
        val length = maxLength ?: return
        if (length >= 1) return
        fail(::maxLength, "must keep at least one entry", ViolationCodes.INVALID_MAX_LENGTH)
    }

    override fun toString(): String = "QueueConfiguration(name=$name, group=$group, consumer=$consumer, " +
        "batchSize=$batchSize, visibilityTimeout=$visibilityTimeout, maxDeliveries=$maxDeliveries)"

    private companion object {
        private const val HANDOUT_DIVISOR: Int = 2
    }
}
