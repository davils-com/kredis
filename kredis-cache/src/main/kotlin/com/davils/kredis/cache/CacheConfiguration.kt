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

package com.davils.kredis.cache

import com.davils.kollect.core.MeterRegistry
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.cache.internal.Names
import kotlin.time.TimeSource

/**
 * A cache as [CacheBuilder] describes it.
 *
 * @since 1.0.0
 */
public class CacheConfiguration internal constructor(builder: CacheBuilder) : Validatable {
    /**
     * The name of the cache.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * The most entries of a cache in memory.
     *
     * @since 1.0.0
     */
    public val maxEntries: Int = builder.maxEntries

    /**
     * The registry of the meters, or `null`.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry? = builder.meters

    /**
     * The source of time.
     *
     * @since 1.0.0
     */
    public val timeSource: TimeSource.WithComparableMarks = builder.timeSource

    /**
     * The near cache.
     *
     * @since 1.0.0
     */
    public val nearCache: NearCacheConfiguration = builder.nearCache

    private val isTracked: Boolean = builder.isTracked

    override fun ValidationScope.validate() {
        if (nearCache.isEnabled && !isTracked) {
            fail(::nearCache, "needs a client with client tracking switched on", ViolationCodes.TRACKING_REQUIRED)
        }
        if (!Names.isName(name)) {
            fail(
                ::name,
                "must be 1 to ${Limits.MAX_NAME_LENGTH} lower case letters and digits",
                ViolationCodes.INVALID_NAME,
            )
        }
        if (maxEntries in 1..Limits.MAX_ENTRIES) return
        fail(::maxEntries, "must be between 1 and ${Limits.MAX_ENTRIES}", ViolationCodes.INVALID_SIZE)
    }

    override fun toString(): String = "CacheConfiguration(name=$name, maxEntries=$maxEntries, nearCache=$nearCache)"
}
