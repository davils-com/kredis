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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * The near cache as [NearCacheBuilder] describes it.
 *
 * @since 1.0.0
 */
public class NearCacheConfiguration internal constructor(builder: NearCacheBuilder) : Validatable {
    /**
     * Whether the near cache runs.
     *
     * @since 1.0.0
     */
    public val isEnabled: Boolean = builder.isEnabled

    /**
     * The most entries.
     *
     * @since 1.0.0
     */
    public val maxEntries: Int = builder.maxEntries

    /**
     * How long an entry stays at most.
     *
     * @since 1.0.0
     */
    public val lifetime: Duration = builder.lifetime

    override fun ValidationScope.validate() {
        if (maxEntries !in 1..Limits.MAX_ENTRIES) {
            fail(::maxEntries, "must be between 1 and ${Limits.MAX_ENTRIES}", ViolationCodes.INVALID_SIZE)
        }
        if (lifetime.isPositive() && lifetime.isFinite()) return
        fail(::lifetime, "must be positive and finite", ViolationCodes.INVALID_DURATION)
    }

    override fun toString(): String =
        "NearCacheConfiguration(isEnabled=$isEnabled, maxEntries=$maxEntries, lifetime=$lifetime)"
}
