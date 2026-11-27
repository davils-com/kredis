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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.TimeSource

/**
 * Describes a cache: its name, the size of a cache in memory, its near cache and its meters.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class CacheBuilder internal constructor() : ValidatingBuilder<CacheConfiguration>() {
    override val subject: String get() = "cache"

    internal var nearCache: NearCacheConfiguration = NearCacheBuilder().build()

    internal var isTracked: Boolean = false

    /**
     * The name of the cache, the first part of every key it writes; `cache` by default. 1 to [Limits.MAX_NAME_LENGTH]
     * lower case letters, digits, dots, hyphens and underscores.
     *
     * @since 1.0.0
     */
    public var name: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most entries of a cache in memory, from 1 to [Limits.MAX_ENTRIES]; one hundred thousand by default. A cache
     * in
     * Redis ignores it.
     *
     * @since 1.0.0
     */
    public var maxEntries: Int = DEFAULT_MAX_ENTRIES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the cache are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The source of time the lifetimes of a cache in memory are measured with; the monotonic source by default.
     *
     * @since 1.0.0
     */
    public var timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Configures the near cache.
     *
     * @param configure the near cache.
     * @since 1.0.0
     */
    public fun nearCache(configure: NearCacheBuilder.() -> Unit) {
        nearCache = nested(NearCacheBuilder(), ::nearCache, configure) ?: return
    }

    override fun assemble(): CacheConfiguration = CacheConfiguration(this)

    /**
     * The defaults of a cache.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of a cache unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "cache"

        /**
         * The most entries of a cache in memory unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_ENTRIES: Int = 100_000
    }
}
