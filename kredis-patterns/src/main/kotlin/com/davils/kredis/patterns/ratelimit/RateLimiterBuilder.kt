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

package com.davils.kredis.patterns.ratelimit

import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes a [RateLimiter]: where its keys live and where it reports what it decides. Kredis never logs; no report
 * carries a key.
 *
 * @property limit the limit of every key.
 * @since 1.0.0
 */
@DavilsDsl
public class RateLimiterBuilder internal constructor(public val limit: RateLimit) :
    ValidatingBuilder<RateLimiterConfiguration>() {
    override val subject: String get() = "rate limiter"

    /**
     * The prefix of every key of the limiter; `kredis:rate:` by default. 1 to
     * [com.davils.kredis.patterns.Limits.MAX_PREFIX_LENGTH] characters without braces.
     *
     * @since 1.0.0
     */
    public var prefix: String = DEFAULT_PREFIX
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the limiter are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus the events of the limiter are published on, or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): RateLimiterConfiguration = RateLimiterConfiguration(this)

    /**
     * The defaults of a rate limiter.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The prefix of the keys unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PREFIX: String = "kredis:rate:"
    }
}
