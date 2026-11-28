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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Decides the near cache, which keeps the bytes of recently read entries in the memory of the process and forgets them
 * as soon as client tracking reports a change, or everything when a tracked connection breaks. It needs a client with
 * client tracking switched on. It reads every entry from the primary, whose connections are the tracked ones, also
 * when the client reads from replicas otherwise.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class NearCacheBuilder internal constructor() : ValidatingBuilder<NearCacheConfiguration>() {
    override val subject: String get() = "near cache"

    /**
     * Whether the near cache runs; off by default.
     *
     * @since 1.0.0
     */
    public var isEnabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most entries, from 1 to [Limits.MAX_ENTRIES]; ten thousand by default. The least recently used go first.
     *
     * @since 1.0.0
     */
    public var maxEntries: Int = DEFAULT_MAX_ENTRIES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long an entry stays at most, even without a change; five minutes by default.
     *
     * @since 1.0.0
     */
    public var lifetime: Duration = DEFAULT_LIFETIME
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): NearCacheConfiguration = NearCacheConfiguration(this)

    /**
     * The defaults of a near cache.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most entries unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_ENTRIES: Int = 10_000

        /**
         * How long an entry stays unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LIFETIME: Duration = 5.minutes
    }
}
