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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes a new Bloom filter for `BF.RESERVE`. Not thread safe; it is used once, inside the block of
 * [Bloom.reserve].
 *
 * @since 1.0.0
 */
@DavilsDsl
public class BloomReserveOptionsBuilder internal constructor(
    internal val errorRate: Double,
    internal val capacity: Long,
) : ValidatingBuilder<BloomReserveOptions>() {
    override val subject: String get() = "Bloom filter"

    /**
     * The factor by which the filter grows when it is full, at least 1; the default of the server when `null`, which
     * it is by default. A filter that does not scale cannot grow.
     *
     * @since 1.0.0
     */
    public var expansion: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the filter refuses to grow once it holds its capacity; `false` by default.
     *
     * @since 1.0.0
     */
    public var isNonScaling: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): BloomReserveOptions = BloomReserveOptions(this)
}
