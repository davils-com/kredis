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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.ViolationCodes
import com.davils.kredis.core.internal.validation.positive
import com.davils.kredis.core.internal.validation.within
import kotlin.time.Duration

/**
 * The pool of a client as [PoolBuilder] describes it.
 *
 * @since 1.0.0
 */
public class PoolConfiguration internal constructor(builder: PoolBuilder) : Validatable {
    /**
     * The most connections of the pool.
     *
     * @since 1.0.0
     */
    public val maxSize: Int = builder.maxSize

    /**
     * How many idle connections the pool keeps open.
     *
     * @since 1.0.0
     */
    public val minIdle: Int = builder.minIdle

    /**
     * How long a call waits for a connection.
     *
     * @since 1.0.0
     */
    public val borrowTimeout: Duration = builder.borrowTimeout

    /**
     * How long a connection lives at most.
     *
     * @since 1.0.0
     */
    public val maxAge: Duration = builder.maxAge

    /**
     * How long a connection may stay idle.
     *
     * @since 1.0.0
     */
    public val maxIdle: Duration = builder.maxIdle

    /**
     * When a connection is pinged before it is lent out.
     *
     * @since 1.0.0
     */
    public val healthCheck: HealthCheck = builder.healthCheck

    /**
     * How long a connection may be idle before it is pinged.
     *
     * @since 1.0.0
     */
    public val healthCheckAfter: Duration = builder.healthCheckAfter

    /**
     * How often the pool is maintained.
     *
     * @since 1.0.0
     */
    public val evictionInterval: Duration = builder.evictionInterval

    override fun ValidationScope.validate() {
        within(::maxSize, maxSize, 1..Limits.MAX_POOL_SIZE)
        positive(::borrowTimeout, borrowTimeout)
        positive(::maxAge, maxAge)
        positive(::maxIdle, maxIdle)
        positive(::healthCheckAfter, healthCheckAfter)
        positive(::evictionInterval, evictionInterval)
        if (minIdle in 0..maxSize) return
        fail(::minIdle, "must be between 0 and maxSize", ViolationCodes.INVALID_SIZE)
    }

    override fun toString(): String = "PoolConfiguration(maxSize=$maxSize, minIdle=$minIdle, " +
        "borrowTimeout=$borrowTimeout, maxAge=$maxAge, maxIdle=$maxIdle, healthCheck=$healthCheck)"
}
