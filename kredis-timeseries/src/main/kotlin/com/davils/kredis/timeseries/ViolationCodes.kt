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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the time series commands report when their input is invalid; such a command is
 * never built and its failure is a `ClientFailure.Invalid`.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A label name or value is blank, longer than [Limits.MAX_LABEL_LENGTH], holds a blank, a control character or one
     * of `=!(),`, holds an unpaired surrogate, or spells a keyword of the time series commands, so it could change the
     * structure of a command or reach the server altered.
     *
     * @since 1.0.0
     */
    public val INVALID_LABEL: ViolationCode = ViolationCode("kredis.timeseries.invalid-label")

    /**
     * The filters of a command are empty, match no series on their own, or a filter lists no values.
     *
     * @since 1.0.0
     */
    public val INVALID_FILTER: ViolationCode = ViolationCode("kredis.timeseries.invalid-filter")

    /**
     * A retention is negative or infinite.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kredis.timeseries.invalid-duration")

    /**
     * A chunk size is no multiple of 8 between [Limits.MIN_CHUNK_SIZE] and [Limits.MAX_CHUNK_SIZE].
     *
     * @since 1.0.0
     */
    public val INVALID_CHUNK_SIZE: ViolationCode = ViolationCode("kredis.timeseries.invalid-chunk-size")

    /**
     * A bucket of an aggregation or a rule is shorter than a millisecond or infinite.
     *
     * @since 1.0.0
     */
    public val INVALID_BUCKET: ViolationCode = ViolationCode("kredis.timeseries.invalid-bucket")

    /**
     * A range of values starts above its end or holds NaN.
     *
     * @since 1.0.0
     */
    public val INVALID_VALUE_RANGE: ViolationCode = ViolationCode("kredis.timeseries.invalid-value-range")

    /**
     * An aggregation cannot reduce a group of series.
     *
     * @since 1.0.0
     */
    public val INVALID_REDUCER: ViolationCode = ViolationCode("kredis.timeseries.invalid-reducer")

    /**
     * A value of a sample is NaN, which Redis cannot read.
     *
     * @since 1.0.0
     */
    public val INVALID_NUMBER: ViolationCode = ViolationCode("kredis.timeseries.invalid-number")

    /**
     * A timestamp lies before the epoch.
     *
     * @since 1.0.0
     */
    public val INVALID_TIMESTAMP: ViolationCode = ViolationCode("kredis.timeseries.invalid-timestamp")

    /**
     * A count of samples is below 1.
     *
     * @since 1.0.0
     */
    public val INVALID_COUNT: ViolationCode = ViolationCode("kredis.timeseries.invalid-count")

    /**
     * A list of samples, labels, filters, values or timestamps is empty where it must not be, or longer than its
     * limit in [Limits].
     *
     * @since 1.0.0
     */
    public val TOO_MANY: ViolationCode = ViolationCode("kredis.timeseries.too-many")

    /**
     * An option was set that the command does not take, such as an encoding for `TS.ALTER` or a group for the range
     * of a single series; it is refused rather than silently dropped.
     *
     * @since 1.0.0
     */
    public val NOT_APPLICABLE: ViolationCode = ViolationCode("kredis.timeseries.not-applicable")
}
