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

import kotlin.time.Duration

private const val HASH_FACTOR: Int = 31

/**
 * How a [RateLimiter] counts the permits of a key. Both limits let at most [permits] permits through per [period] on
 * average; they differ at the edges of a period.
 *
 * @since 1.0.0
 */
public sealed interface RateLimit {
    /**
     * The permits per period.
     *
     * @since 1.0.0
     */
    public val permits: Long

    /**
     * The period the permits refill in.
     *
     * @since 1.0.0
     */
    public val period: Duration

    /**
     * A bucket of [permits] permits that refills continuously, one permit every `period / permits`, and starts full,
     * so a quiet key allows a burst of the whole bucket. It keeps two numbers per key; permits from 1 to
     * [com.davils.kredis.patterns.Limits.MAX_PERMITS].
     *
     * @property permits the size of the bucket and the permits per period.
     * @property period the time an empty bucket takes to refill.
     * @since 1.0.0
     */
    public class TokenBucket(override val permits: Long, override val period: Duration) : RateLimit {
        override fun equals(other: Any?): Boolean =
            other is TokenBucket && other.permits == permits && other.period == period

        override fun hashCode(): Int = permits.hashCode() * HASH_FACTOR + period.hashCode()

        override fun toString(): String = "TokenBucket($permits per $period)"
    }

    /**
     * A sliding log of the permits: within any span of one [period], at most [permits] permits are handed out. It
     * keeps one entry per permit of the last period per key; permits from 1 to
     * [com.davils.kredis.patterns.Limits.MAX_WINDOW_PERMITS].
     *
     * @property permits the permits within any span of one period.
     * @property period the span.
     * @since 1.0.0
     */
    public class SlidingWindow(override val permits: Long, override val period: Duration) : RateLimit {
        override fun equals(other: Any?): Boolean =
            other is SlidingWindow && other.permits == permits && other.period == period

        override fun hashCode(): Int = permits.hashCode() * HASH_FACTOR + period.hashCode()

        override fun toString(): String = "SlidingWindow($permits per $period)"
    }
}
