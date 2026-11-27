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

import com.davils.kredis.core.command.Key
import com.davils.kredis.timeseries.option.SeriesAggregation
import kotlin.time.Duration

/**
 * A compaction rule of a series. Its `toString` never shows the key.
 *
 * @property destination the key of the series the rule writes to.
 * @property bucket the length of a bucket.
 * @property aggregation how the samples of a bucket are combined.
 * @since 1.0.0
 */
public class SeriesRule(
    public val destination: Key,
    public val bucket: Duration,
    public val aggregation: SeriesAggregation,
) {
    private val parts: List<Any> get() = listOf(destination, bucket, aggregation)

    override fun equals(other: Any?): Boolean = other is SeriesRule && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "SeriesRule(bucket=$bucket, aggregation=$aggregation)"
}
