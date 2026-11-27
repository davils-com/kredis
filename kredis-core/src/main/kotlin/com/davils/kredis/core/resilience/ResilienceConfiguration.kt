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

package com.davils.kredis.core.resilience

import com.davils.kontinuity.bulkhead.BulkheadConfig
import com.davils.kontinuity.circuitbreaker.CircuitBreakerConfig
import com.davils.kontinuity.core.backoff.Backoff
import com.davils.kontinuity.ratelimiter.RateLimiterConfig
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.internal.validation.within

/**
 * The resilience of a client as [ResilienceBuilder] describes it.
 *
 * @since 1.0.0
 */
public class ResilienceConfiguration internal constructor(builder: ResilienceBuilder) : Validatable {
    /**
     * How often a command is tried at most.
     *
     * @since 1.0.0
     */
    public val attempts: Int = builder.attempts

    /**
     * How long a command waits before its next attempt.
     *
     * @since 1.0.0
     */
    public val backoff: Backoff = builder.backoff

    /**
     * Whether an idempotent command is tried again after a failure whose result is unknown.
     *
     * @since 1.0.0
     */
    public val isUncertainRetried: Boolean = builder.isUncertainRetried

    /**
     * The circuit breaker in front of the commands, or `null`.
     *
     * @since 1.0.0
     */
    public val circuitBreaker: CircuitBreakerConfig? = builder.circuitBreaker

    /**
     * The circuit breaker in front of opening connections, or `null`.
     *
     * @since 1.0.0
     */
    public val connectCircuitBreaker: CircuitBreakerConfig? = builder.connectCircuitBreaker

    /**
     * The bulkhead, or `null`.
     *
     * @since 1.0.0
     */
    public val bulkhead: BulkheadConfig? = builder.bulkhead

    /**
     * The rate limiter, or `null`.
     *
     * @since 1.0.0
     */
    public val rateLimiter: RateLimiterConfig? = builder.rateLimiter

    override fun ValidationScope.validate() {
        within(::attempts, attempts, 1..MAX_ATTEMPTS)
    }

    override fun toString(): String = "ResilienceConfiguration(attempts=$attempts, " +
        "isUncertainRetried=$isUncertainRetried, circuitBreaker=${circuitBreaker != null}, " +
        "bulkhead=${bulkhead != null}, rateLimiter=${rateLimiter != null})"

    private companion object {
        private const val MAX_ATTEMPTS: Int = 10
    }
}
