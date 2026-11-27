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

package com.davils.kredis.timeseries

/**
 * The limits every input of the time series commands is checked against before a command is built; nothing is
 * truncated silently.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most samples one `TS.MADD` carries.
     *
     * @since 1.0.0
     */
    public const val MAX_SAMPLES: Int = 100_000

    /**
     * The most labels of a series, and the most labels a range selects.
     *
     * @since 1.0.0
     */
    public const val MAX_LABELS: Int = 1_024

    /**
     * The longest label name or value, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_LABEL_LENGTH: Int = 1_024

    /**
     * The most filters of one command.
     *
     * @since 1.0.0
     */
    public const val MAX_FILTERS: Int = 1_024

    /**
     * The most values one filter lists.
     *
     * @since 1.0.0
     */
    public const val MAX_FILTER_VALUES: Int = 1_024

    /**
     * The most timestamps a range filters by, as Redis takes them.
     *
     * @since 1.0.0
     */
    public const val MAX_TIMESTAMPS: Int = 128

    /**
     * The smallest chunk of a series, in bytes.
     *
     * @since 1.0.0
     */
    public const val MIN_CHUNK_SIZE: Long = 48

    /**
     * The largest chunk of a series, in bytes.
     *
     * @since 1.0.0
     */
    public const val MAX_CHUNK_SIZE: Long = 1_048_576
}
