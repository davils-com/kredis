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

package com.davils.kredis.probabilistic.topk

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.internal.POSITIVE
import com.davils.kredis.probabilistic.internal.shown
import com.davils.kredis.probabilistic.internal.size

/**
 * A new top-k as [TopKReserveOptionsBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TopKReserveOptions internal constructor(builder: TopKReserveOptionsBuilder) : Validatable {
    /**
     * The number of items the top-k keeps, at least 1.
     *
     * @since 1.0.0
     */
    public val k: Long = builder.k

    /**
     * The number of counters in a row, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val width: Long? = builder.width

    /**
     * The number of rows, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val depth: Long? = builder.depth

    /**
     * The probability that a counter of another item decays, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val decay: Double? = builder.decay

    override fun ValidationScope.validate() {
        size(::k, k, POSITIVE)
        size(::width, width, POSITIVE)
        size(::depth, depth, POSITIVE)
        val factor = decay ?: return
        if (factor > 0.0 && factor <= 1.0) return
        fail(::decay, "must lie above 0 and at most at 1", ViolationCodes.INVALID_RATE)
    }

    override fun toString(): String =
        "TopKReserveOptions(k=$k, width=${shown(width)}, depth=${shown(depth)}, decay=${shown(decay)})"
}
