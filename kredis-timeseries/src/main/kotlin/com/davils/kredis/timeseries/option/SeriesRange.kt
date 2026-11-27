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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.timeseries.option

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.timeseries.Limits
import com.davils.kredis.timeseries.ViolationCodes
import com.davils.kredis.timeseries.filter.SeriesFilter
import com.davils.kredis.timeseries.internal.bucket
import com.davils.kredis.timeseries.internal.instantOrNull
import com.davils.kredis.timeseries.internal.label
import com.davils.kredis.timeseries.internal.labelNames
import com.davils.kredis.timeseries.internal.seriesFilters
import com.davils.kredis.timeseries.internal.shown
import com.davils.kredis.timeseries.internal.timestamp
import com.davils.kredis.timeseries.model.SeriesBuckets
import com.davils.kredis.timeseries.model.SeriesGroup
import kotlin.time.Instant

/**
 * A range as [SeriesRangeBuilder] describes it. Its `toString` never shows a filter value or a label.
 *
 * @since 1.0.0
 */
public class SeriesRange internal constructor(builder: SeriesRangeBuilder) : Validatable {
    /**
     * The earliest timestamp of the range.
     *
     * @since 1.0.0
     */
    public val from: SeriesBound = builder.from

    /**
     * The latest timestamp of the range.
     *
     * @since 1.0.0
     */
    public val to: SeriesBound = builder.to

    /**
     * The filters that select the series, or `null` for the range of a single series.
     *
     * @since 1.0.0
     */
    public val filters: List<SeriesFilter>? = builder.filters?.immutableList()

    /**
     * Whether the latest, still open bucket of a compacted series is reported too.
     *
     * @since 1.0.0
     */
    public val isLatest: Boolean = builder.isLatest

    /**
     * The most samples reported per series, or `null` for every sample.
     *
     * @since 1.0.0
     */
    public val count: Long? = builder.count

    /**
     * The only timestamps reported, or none to report every timestamp.
     *
     * @since 1.0.0
     */
    public val timestamps: List<Instant> = builder.timestamps.immutableList()

    /**
     * The only values reported, or `null` to report every value.
     *
     * @since 1.0.0
     */
    public val values: ClosedFloatingPointRange<Double>? = builder.values

    /**
     * The aggregation into buckets, or `null` for the raw samples.
     *
     * @since 1.0.0
     */
    public val buckets: SeriesBuckets? = builder.buckets

    /**
     * Which labels a range of many series reports.
     *
     * @since 1.0.0
     */
    public val labels: SeriesLabels = builder.labels

    /**
     * The grouping of a range of many series, or `null`.
     *
     * @since 1.0.0
     */
    public val group: SeriesGroup? = builder.group

    override fun ValidationScope.validate() {
        timestamp(::from, from.instantOrNull())
        timestamp(::to, to.instantOrNull())
        val counted = count ?: 1
        if (counted < 1) fail(::count, "must be at least 1", ViolationCodes.INVALID_COUNT)
        timestamps()
        if (values?.isEmpty() == true) {
            fail(::values, "must not start above its end or hold NaN", ViolationCodes.INVALID_VALUE_RANGE)
        }
        buckets?.let { found -> bucket(::buckets, found.bucket) }
        val selected = filters
        if (selected == null) {
            single()
            return
        }
        many(selected)
    }

    override fun toString(): String =
        "SeriesRange(count=${shown(count)}, buckets=${shown(buckets)}, filters=${shown(filters?.size)})"

    private fun ValidationScope.timestamps() {
        if (timestamps.size > Limits.MAX_TIMESTAMPS) {
            fail(::timestamps, "must hold at most ${Limits.MAX_TIMESTAMPS} timestamps", ViolationCodes.TOO_MANY)
            return
        }
        each(::timestamps, timestamps) { instant ->
            val isBeforeEpoch = instant.toEpochMilliseconds() < 0
            if (isBeforeEpoch) fail("must not lie before the epoch", ViolationCodes.INVALID_TIMESTAMP)
        }
    }

    private fun ValidationScope.single() {
        if (labels != SeriesLabels.None) fail(::labels, MANY_ONLY, ViolationCodes.NOT_APPLICABLE)
        if (group != null) fail(::group, MANY_ONLY, ViolationCodes.NOT_APPLICABLE)
    }

    private fun ValidationScope.many(selected: List<SeriesFilter>) {
        seriesFilters(::filters, selected)
        (labels as? SeriesLabels.Selected)?.let { chosen -> labelNames(::labels, chosen.names) }
        val grouped = group ?: return
        label(::group, grouped.label)
        if (grouped.reducer.isReducer) return
        fail(::group, "cannot reduce a group with this aggregation", ViolationCodes.INVALID_REDUCER)
    }

    private companion object {
        private const val MANY_ONLY: String = "applies only to a range of many series"
    }
}
