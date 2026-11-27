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

package com.davils.kredis.timeseries.option

import kotlin.time.Instant

/**
 * A bound of a range of timestamps.
 *
 * @since 1.0.0
 */
public sealed interface SeriesBound {
    /**
     * The earliest sample, `-`.
     *
     * @since 1.0.0
     */
    public object Earliest : SeriesBound {
        override fun toString(): String = "Earliest"
    }

    /**
     * The latest sample, `+`.
     *
     * @since 1.0.0
     */
    public object Latest : SeriesBound {
        override fun toString(): String = "Latest"
    }

    /**
     * A point in time, sent in whole milliseconds since the epoch; it must not lie before the epoch.
     *
     * @property instant the point in time.
     * @since 1.0.0
     */
    public class At(public val instant: Instant) : SeriesBound {
        override fun equals(other: Any?): Boolean = other is At && other.instant == instant

        override fun hashCode(): Int = instant.hashCode()

        override fun toString(): String = "At($instant)"
    }
}
