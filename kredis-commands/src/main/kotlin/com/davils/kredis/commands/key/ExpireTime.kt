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

package com.davils.kredis.commands.key

import kotlin.time.Instant

/**
 * When a key expires, as `PEXPIRETIME` answers.
 *
 * @since 1.0.0
 */
public sealed interface ExpireTime {
    /**
     * The key does not exist.
     *
     * @since 1.0.0
     */
    public object Missing : ExpireTime {
        override fun toString(): String = "Missing"
    }

    /**
     * The key exists and never expires.
     *
     * @since 1.0.0
     */
    public object Persistent : ExpireTime {
        override fun toString(): String = "Persistent"
    }

    /**
     * The key expires at [instant].
     *
     * @property instant when it expires, in whole milliseconds since the epoch.
     * @since 1.0.0
     */
    public class At(public val instant: Instant) : ExpireTime {
        override fun equals(other: Any?): Boolean = other is At && other.instant == instant

        override fun hashCode(): Int = instant.hashCode()

        override fun toString(): String = "At($instant)"
    }
}
