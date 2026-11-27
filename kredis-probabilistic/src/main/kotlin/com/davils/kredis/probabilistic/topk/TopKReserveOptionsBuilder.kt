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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes a new top-k for `TOPK.RESERVE`. Without [shape], the server picks the width, the depth and the decay. Not
 * thread safe; it is used once, inside the block of [TopK.reserve].
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TopKReserveOptionsBuilder internal constructor(internal val k: Long) :
    ValidatingBuilder<TopKReserveOptions>() {
    internal var width: Long? = null

    internal var depth: Long? = null

    internal var decay: Double? = null

    override val subject: String get() = "top-k"

    /**
     * Sets the size of the sketch behind the top-k; the server takes all three or none.
     *
     * @param width the number of counters in a row, at least 1.
     * @param depth the number of rows, at least 1.
     * @param decay the probability that a counter of another item decays, above 0 and at most 1.
     * @since 1.0.0
     */
    public fun shape(width: Long, depth: Long, decay: Double) {
        checkOpen()
        this.width = width
        this.depth = depth
        this.decay = decay
    }

    override fun assemble(): TopKReserveOptions = TopKReserveOptions(this)
}
