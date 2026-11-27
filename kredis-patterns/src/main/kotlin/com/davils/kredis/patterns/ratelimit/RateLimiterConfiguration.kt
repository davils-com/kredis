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

package com.davils.kredis.patterns.ratelimit

import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.patterns.Limits
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.Rules.counted
import com.davils.kredis.patterns.internal.Rules.lasting
import com.davils.kredis.patterns.internal.Rules.prefixed

/**
 * A [RateLimiter] as [RateLimiterBuilder] describes it.
 *
 * @since 1.0.0
 */
public class RateLimiterConfiguration internal constructor(builder: RateLimiterBuilder) : Validatable {
    /**
     * The limit of every key.
     *
     * @since 1.0.0
     */
    public val limit: RateLimit = builder.limit

    /**
     * The prefix of every key of the limiter.
     *
     * @since 1.0.0
     */
    public val prefix: String = builder.prefix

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

    internal val maxPermits: Long
        get() = when (limit) {
            is RateLimit.TokenBucket -> Limits.MAX_PERMITS
            is RateLimit.SlidingWindow -> Limits.MAX_WINDOW_PERMITS
        }

    override fun ValidationScope.validate() {
        prefixed(::prefix, prefix)
        within(::limit) {
            counted(
                property = RateLimit::permits,
                count = limit.permits,
                maximum = maxPermits,
                code = ViolationCodes.INVALID_PERMITS,
            )
            lasting(RateLimit::period, limit.period, ViolationCodes.INVALID_PERIOD)
        }
    }

    override fun toString(): String = "RateLimiterConfiguration(prefix=$prefix, limit=$limit)"
}
