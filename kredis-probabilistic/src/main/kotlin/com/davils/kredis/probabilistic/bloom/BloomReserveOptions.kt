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

package com.davils.kredis.probabilistic.bloom

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.internal.POSITIVE
import com.davils.kredis.probabilistic.internal.rate
import com.davils.kredis.probabilistic.internal.shown
import com.davils.kredis.probabilistic.internal.size

/**
 * A new Bloom filter as [BloomReserveOptionsBuilder] describes it.
 *
 * @since 1.0.0
 */
public class BloomReserveOptions internal constructor(builder: BloomReserveOptionsBuilder) : Validatable {
    /**
     * The rate of false positives, strictly between 0 and 1.
     *
     * @since 1.0.0
     */
    public val errorRate: Double = builder.errorRate

    /**
     * The number of items the filter holds at that rate, at least 1.
     *
     * @since 1.0.0
     */
    public val capacity: Long = builder.capacity

    /**
     * The factor by which the filter grows, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val expansion: Long? = builder.expansion

    /**
     * Whether the filter refuses to grow.
     *
     * @since 1.0.0
     */
    public val isNonScaling: Boolean = builder.isNonScaling

    override fun ValidationScope.validate() {
        rate(::errorRate, errorRate)
        size(::capacity, capacity, POSITIVE)
        size(::expansion, expansion, POSITIVE)
        if (!isNonScaling || expansion == null) return
        fail(::expansion, "must not be set for a filter that does not scale", ViolationCodes.MISMATCH)
    }

    override fun toString(): String = "BloomReserveOptions(errorRate=${shown(
        errorRate,
    )}, capacity=${shown(capacity)}, " +
        "expansion=${shown(expansion)}, isNonScaling=$isNonScaling)"
}
