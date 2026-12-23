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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger

/**
 * The configuration of a [PubSub] as [PubSubBuilder] describes it.
 *
 * @since 1.0.0
 */
public class PubSubConfiguration internal constructor(builder: PubSubBuilder) : Validatable {
    /**
     * How many messages a subscriber that falls behind keeps.
     *
     * @since 1.0.0
     */
    public val bufferCapacity: Int = builder.bufferCapacity

    /**
     * Which message is dropped when the buffer of a subscriber is full.
     *
     * @since 1.0.0
     */
    public val overflow: Overflow = builder.overflow

    /**
     * How long the Pub/Sub waits before it opens its subscriber connection again.
     *
     * @since 1.0.0
     */
    public val backoff: Backoff = builder.backoff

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
     * The logger the Pub/Sub writes to.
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
        if (bufferCapacity !in 1..PubSubBuilder.MAX_BUFFER_CAPACITY) {
            fail(
                ::bufferCapacity,
                "must be between 1 and ${PubSubBuilder.MAX_BUFFER_CAPACITY}",
                ViolationCodes.INVALID_BUFFER_CAPACITY,
            )
        }
        if (backoff.maximum.isPositive()) return
        fail(::backoff, "must wait before a reconnect", ViolationCodes.INVALID_BACKOFF)
    }

    override fun toString(): String = "PubSubConfiguration(bufferCapacity=$bufferCapacity, overflow=$overflow, " +
        "backoff=$backoff, meters=${meters != null}, events=${events != null})"
}
