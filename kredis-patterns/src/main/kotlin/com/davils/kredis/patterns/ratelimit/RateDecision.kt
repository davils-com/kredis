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

/**
 * What a [RateLimiter] decided on a request.
 *
 * @since 1.0.0
 */
public sealed interface RateDecision {
    /**
     * The permits were taken.
     *
     * @property remaining how many whole permits the key has left now.
     * @since 1.0.0
     */
    public class Allowed(public val remaining: Long) : RateDecision {
        override fun equals(other: Any?): Boolean = other is Allowed && other.remaining == remaining

        override fun hashCode(): Int = remaining.hashCode()

        override fun toString(): String = "Allowed(remaining=$remaining)"
    }

    /**
     * The permits were refused and nothing was taken.
     *
     * @property retryAfter how long until the permits are free, if no other request takes them first.
     * @since 1.0.0
     */
    public class Denied(public val retryAfter: Duration) : RateDecision {
        override fun equals(other: Any?): Boolean = other is Denied && other.retryAfter == retryAfter

        override fun hashCode(): Int = retryAfter.hashCode()

        override fun toString(): String = "Denied(retryAfter=$retryAfter)"
    }
}
