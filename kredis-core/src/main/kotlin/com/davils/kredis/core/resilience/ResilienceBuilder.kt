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
import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.ratelimiter.RateLimiterConfig
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Decides how a client protects itself and its server through kontinuity: how often a command is tried, how long it
 * waits between attempts, and whether a circuit breaker, a bulkhead and a rate limiter stand in front of the server.
 * A command is only tried again when that cannot repeat work: a read-only command after every transient or uncertain
 * failure, an idempotent one after transient failures and, when [isUncertainRetried] allows it, after uncertain ones,
 * and an unsafe one only after a failure that happened before it was written.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ResilienceBuilder internal constructor() : ValidatingBuilder<ResilienceConfiguration>() {
    override val subject: String get() = "resilience"

    /**
     * How often a command is tried at most, the first attempt included, from 1 to 10; three by default.
     *
     * @since 1.0.0
     */
    public var attempts: Int = DEFAULT_ATTEMPTS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a command waits before its next attempt; an exponential backoff from 20 milliseconds to one second
     * with equal jitter by default.
     *
     * @since 1.0.0
     */
    public var backoff: Backoff = DEFAULT_BACKOFF
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether an idempotent command is tried again after a failure whose result is unknown; off by default. An
     * idempotent command such as `SET` without options repeats its effect harmlessly, but it may overwrite a write
     * that happened in between.
     *
     * @since 1.0.0
     */
    public var isUncertainRetried: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The circuit breaker in front of the commands, or `null` for none, the default. It counts the failures of the
     * server and of the connection, never an error a command caused itself, such as a wrong type.
     *
     * @since 1.0.0
     */
    public var circuitBreaker: CircuitBreakerConfig? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The circuit breaker in front of opening connections, or `null` for none, the default.
     *
     * @since 1.0.0
     */
    public var connectCircuitBreaker: CircuitBreakerConfig? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bulkhead that limits the concurrent calls of the client, or `null` for none, the default.
     *
     * @since 1.0.0
     */
    public var bulkhead: BulkheadConfig? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The rate limiter that limits the calls of the client, or `null` for none, the default.
     *
     * @since 1.0.0
     */
    public var rateLimiter: RateLimiterConfig? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ResilienceConfiguration = ResilienceConfiguration(this)

    /**
     * The defaults of the resilience.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How often a command is tried unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_ATTEMPTS: Int = 3

        /**
         * How long a command waits before its next attempt unless another backoff is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BACKOFF: Backoff = exponential(
            initial = 20.milliseconds,
            maximum = 1.seconds,
        ).jittered(Jitter.Equal)
    }
}
