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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes a new cuckoo filter for `CF.RESERVE`. Every setting left `null`, as it is by default, takes the default
 * of the server. Not thread safe; it is used once, inside the block of [Cuckoo.reserve].
 *
 * @since 1.0.0
 */
@DavilsDsl
public class CuckooReserveOptionsBuilder internal constructor(internal val capacity: Long) :
    ValidatingBuilder<CuckooReserveOptions>() {
    override val subject: String get() = "cuckoo filter"

    /**
     * The number of items in a bucket, from 1 to `Limits.MAX_BUCKET_SIZE`.
     *
     * @since 1.0.0
     */
    public var bucketSize: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most attempts to swap items before the filter declares itself full, from 1 to `Limits.MAX_ITERATIONS`.
     *
     * @since 1.0.0
     */
    public var maxIterations: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The factor by which the filter grows when it is full, from 0 to `Limits.MAX_CUCKOO_EXPANSION`.
     *
     * @since 1.0.0
     */
    public var expansion: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): CuckooReserveOptions = CuckooReserveOptions(this)
}
