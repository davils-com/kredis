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

/**
 * How the samples of a bucket, or the series of a group, are combined into one value.
 *
 * @property token the name Redis reads.
 * @property isReducer whether it can also reduce a group of series in `TS.MRANGE ... GROUPBY`.
 * @since 1.0.0
 */
public enum class SeriesAggregation(internal val token: String, public val isReducer: Boolean) {
    /**
     * The mean.
     *
     * @since 1.0.0
     */
    Average("avg", isReducer = true),

    /**
     * The sum.
     *
     * @since 1.0.0
     */
    Sum("sum", isReducer = true),

    /**
     * The smallest value.
     *
     * @since 1.0.0
     */
    Min("min", isReducer = true),

    /**
     * The largest value.
     *
     * @since 1.0.0
     */
    Max("max", isReducer = true),

    /**
     * The difference between the largest and the smallest value.
     *
     * @since 1.0.0
     */
    Range("range", isReducer = true),

    /**
     * The number of values.
     *
     * @since 1.0.0
     */
    Count("count", isReducer = true),

    /**
     * The value with the lowest timestamp.
     *
     * @since 1.0.0
     */
    First("first", isReducer = false),

    /**
     * The value with the highest timestamp.
     *
     * @since 1.0.0
     */
    Last("last", isReducer = false),

    /**
     * The standard deviation of the population.
     *
     * @since 1.0.0
     */
    PopulationDeviation("std.p", isReducer = true),

    /**
     * The standard deviation of a sample.
     *
     * @since 1.0.0
     */
    SampleDeviation("std.s", isReducer = true),

    /**
     * The variance of the population.
     *
     * @since 1.0.0
     */
    PopulationVariance("var.p", isReducer = true),

    /**
     * The variance of a sample.
     *
     * @since 1.0.0
     */
    SampleVariance("var.s", isReducer = true),

    /**
     * The mean weighted by time.
     *
     * @since 1.0.0
     */
    TimeWeightedAverage("twa", isReducer = false),
    ;

    internal companion object {
        private val byToken: Map<String, SeriesAggregation> =
            entries.associateBy { aggregation -> aggregation.token.uppercase() }

        fun of(token: String): SeriesAggregation? = byToken[token.uppercase()]
    }
}
