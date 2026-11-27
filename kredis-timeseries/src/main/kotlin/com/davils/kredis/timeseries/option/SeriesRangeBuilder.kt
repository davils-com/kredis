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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.timeseries.filter.SeriesFilter
import com.davils.kredis.timeseries.model.SeriesBuckets
import com.davils.kredis.timeseries.model.SeriesGroup
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Describes a range of `TS.RANGE`, `TS.REVRANGE`, `TS.MRANGE` or `TS.MREVRANGE`. Not thread safe; it is used once,
 * inside the block of `TimeSeries.range` or `TimeSeries.ranges`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SeriesRangeBuilder internal constructor(
    internal val from: SeriesBound,
    internal val to: SeriesBound,
    internal val filters: List<SeriesFilter>?,
) : ValidatingBuilder<SeriesRange>() {
    internal val timestamps: MutableList<Instant> = mutableListOf()

    internal var values: ClosedFloatingPointRange<Double>? = null

    internal var buckets: SeriesBuckets? = null

    internal var group: SeriesGroup? = null

    override val subject: String get() = "time series range"

    /**
     * Whether the latest, still open bucket of a compacted series is reported too; `false` by default.
     *
     * @since 1.0.0
     */
    public var isLatest: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most samples, or buckets, reported per series, at least 1; every sample when `null`, as it is by default.
     *
     * @since 1.0.0
     */
    public var count: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Which labels a range of many series reports; [SeriesLabels.None] by default. The range of a single series
     * reports no labels and refuses any other choice.
     *
     * @since 1.0.0
     */
    public var labels: SeriesLabels = SeriesLabels.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Keeps only the samples at these timestamps, at most `Limits.MAX_TIMESTAMPS` in all, none before the epoch.
     *
     * @param instants the timestamps, sent in whole milliseconds.
     * @since 1.0.0
     */
    public fun timestamps(vararg instants: Instant) {
        checkOpen()
        timestamps += instants
    }

    /**
     * Keeps only the samples whose value lies in [range]; neither end may be NaN.
     *
     * @param range the values.
     * @since 1.0.0
     */
    public fun values(range: ClosedFloatingPointRange<Double>) {
        checkOpen()
        values = range
    }

    /**
     * Aggregates the samples into buckets of time.
     *
     * @param aggregation how the samples of a bucket are combined.
     * @param bucket the length of a bucket, at least a millisecond, sent in whole milliseconds.
     * @param isEmptyIncluded whether buckets without samples are reported too.
     * @since 1.0.0
     */
    public fun aggregate(aggregation: SeriesAggregation, bucket: Duration, isEmptyIncluded: Boolean = false) {
        checkOpen()
        buckets = SeriesBuckets(aggregation, bucket, isEmptyIncluded)
    }

    /**
     * Groups the series of a range of many series by a label and reduces every group to one series; the range of a
     * single series refuses it.
     *
     * @param label the name of the label, a valid label.
     * @param reducer how a group is reduced; it must be a reducer.
     * @since 1.0.0
     */
    public fun groupBy(label: String, reducer: SeriesAggregation) {
        checkOpen()
        group = SeriesGroup(label, reducer)
    }

    override fun assemble(): SeriesRange = SeriesRange(this)
}
