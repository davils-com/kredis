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

package com.davils.kredis.probabilistic.cuckoo

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.internal.POSITIVE
import com.davils.kredis.probabilistic.internal.shown
import com.davils.kredis.probabilistic.internal.size

/**
 * A new cuckoo filter as [CuckooReserveOptionsBuilder] describes it.
 *
 * @since 1.0.0
 */
public class CuckooReserveOptions internal constructor(builder: CuckooReserveOptionsBuilder) : Validatable {
    /**
     * The number of items the filter holds, at least 1.
     *
     * @since 1.0.0
     */
    public val capacity: Long = builder.capacity

    /**
     * The number of items in a bucket, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val bucketSize: Long? = builder.bucketSize

    /**
     * The most attempts to swap items, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val maxIterations: Long? = builder.maxIterations

    /**
     * The growth factor, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val expansion: Long? = builder.expansion

    override fun ValidationScope.validate() {
        size(::capacity, capacity, POSITIVE)
        size(::bucketSize, bucketSize, 1..Limits.MAX_BUCKET_SIZE)
        size(::maxIterations, maxIterations, 1..Limits.MAX_ITERATIONS)
        size(::expansion, expansion, 0..Limits.MAX_CUCKOO_EXPANSION)
    }

    override fun toString(): String = "CuckooReserveOptions(capacity=$capacity, " +
        "bucketSize=${shown(bucketSize)}, " +
        "maxIterations=${shown(maxIterations)}, expansion=${shown(expansion)})"
}
