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

package com.davils.kredis.commands

import kotlin.time.Duration
import kotlin.time.Instant

/**
 * When a key or a field expires, in milliseconds. Redis refuses a time to live of zero or less, which includes a
 * duration of less than one millisecond.
 *
 * @since 1.0.0
 */
public sealed interface Expiry : Lifetime {
    /**
     * Expires after [duration], counted from the moment the server runs the command. A command with it repeats
     * differently, so it is never declared idempotent.
     *
     * @property duration how long the key lives, in whole milliseconds.
     * @since 1.0.0
     */
    public class In(public val duration: Duration) : Expiry {
        override fun equals(other: Any?): Boolean = other is In && other.duration == duration

        override fun hashCode(): Int = duration.hashCode()

        override fun toString(): String = "In($duration)"
    }

    /**
     * Expires at [instant]; an instant in the past deletes the key at once.
     *
     * @property instant when the key expires, in whole milliseconds since the epoch.
     * @since 1.0.0
     */
    public class At(public val instant: Instant) : Expiry {
        override fun equals(other: Any?): Boolean = other is At && other.instant == instant

        override fun hashCode(): Int = instant.hashCode()

        override fun toString(): String = "At($instant)"
    }
}
