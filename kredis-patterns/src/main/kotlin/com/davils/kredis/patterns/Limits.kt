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

package com.davils.kredis.patterns

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * The hard limits of the patterns. Every name, key and number a caller hands in is checked against them before
 * anything is sent; nothing is truncated.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The longest prefix of the keys of a pattern, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_PREFIX_LENGTH: Int = 128

    /**
     * The longest name of a lock, key of an idempotent request or key of a rate limit, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_KEY_LENGTH: Int = 512

    /**
     * The longest name of a queue, a consumer group or a consumer, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_NAME_LENGTH: Int = 128

    /**
     * The most permits of a token bucket, and the most one request asks for.
     *
     * @since 1.0.0
     */
    public const val MAX_PERMITS: Long = 1_000_000

    /**
     * The most permits of a sliding window, which keeps one entry per permit in Redis.
     *
     * @since 1.0.0
     */
    public const val MAX_WINDOW_PERMITS: Long = 10_000

    /**
     * The most entries a queue reads or reclaims at once.
     *
     * @since 1.0.0
     */
    public const val MAX_BATCH_SIZE: Long = 1_000

    /**
     * The most deliveries of one entry of a queue before it becomes a dead letter.
     *
     * @since 1.0.0
     */
    public const val MAX_DELIVERIES: Long = 1_000

    /**
     * The longest lease, retention, period or timeout of a pattern: 365 days.
     *
     * @since 1.0.0
     */
    public val MAX_DURATION: Duration = 365.days
}
