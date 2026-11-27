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

package com.davils.kredis.timeseries.model

import com.davils.kredis.timeseries.option.SeriesAggregation
import kotlin.time.Duration

/**
 * The aggregation of a range into buckets of time.
 *
 * @property aggregation how the samples of a bucket are combined.
 * @property bucket the length of a bucket, sent in whole milliseconds.
 * @property isEmptyIncluded whether buckets without samples are reported too.
 * @since 1.0.0
 */
public class SeriesBuckets(
    public val aggregation: SeriesAggregation,
    public val bucket: Duration,
    public val isEmptyIncluded: Boolean,
) {
    private val parts: List<Any> get() = listOf(aggregation, bucket, isEmptyIncluded)

    override fun equals(other: Any?): Boolean = other is SeriesBuckets && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String =
        "SeriesBuckets(aggregation=$aggregation, bucket=$bucket, isEmptyIncluded=$isEmptyIncluded)"
}
