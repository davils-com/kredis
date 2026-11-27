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

package com.davils.kredis.core.pool

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Decides the pool of a client, which lends a connection of its own to every transaction and every exclusive scope.
 * Plain commands and pipelines never use it; they share the multiplexed connections of the client.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class PoolBuilder internal constructor() : ValidatingBuilder<PoolConfiguration>() {
    override val subject: String get() = "pool"

    /**
     * The most connections of the pool, from 1 to `Limits.MAX_POOL_SIZE`; eight by default.
     *
     * @since 1.0.0
     */
    public var maxSize: Int = DEFAULT_MAX_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many idle connections the pool keeps open, at most [maxSize]; none by default.
     *
     * @since 1.0.0
     */
    public var minIdle: Int = 0
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a call waits for a connection of the pool; five seconds by default.
     *
     * @since 1.0.0
     */
    public var borrowTimeout: Duration = DEFAULT_BORROW_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection lives at most; thirty minutes by default.
     *
     * @since 1.0.0
     */
    public var maxAge: Duration = DEFAULT_MAX_AGE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection may stay idle in the pool; five minutes by default.
     *
     * @since 1.0.0
     */
    public var maxIdle: Duration = DEFAULT_MAX_IDLE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * When a connection is pinged before it is lent out; [HealthCheck.WhenIdle] by default.
     *
     * @since 1.0.0
     */
    public var healthCheck: HealthCheck = HealthCheck.WhenIdle
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection may be idle before [HealthCheck.WhenIdle] pings it; thirty seconds by default.
     *
     * @since 1.0.0
     */
    public var healthCheckAfter: Duration = DEFAULT_HEALTH_CHECK_AFTER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the pool closes old and idle connections and opens the ones [minIdle] asks for; every minute by
     * default.
     *
     * @since 1.0.0
     */
    public var evictionInterval: Duration = DEFAULT_EVICTION_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): PoolConfiguration = PoolConfiguration(this)

    /**
     * The defaults of a pool.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most connections unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_SIZE: Int = 8

        /**
         * How long a call waits for a connection unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BORROW_TIMEOUT: Duration = 5.seconds

        /**
         * How long a connection lives unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MAX_AGE: Duration = 30.minutes

        /**
         * How long a connection may stay idle unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MAX_IDLE: Duration = 5.minutes

        /**
         * How long a connection may be idle before it is pinged unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_HEALTH_CHECK_AFTER: Duration = 30.seconds

        /**
         * How often the pool is maintained unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_EVICTION_INTERVAL: Duration = 1.minutes
    }
}
