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

package com.davils.kredis.timeseries.internal

import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.timeseries.filter.SeriesFilter
import com.davils.kredis.timeseries.option.SeriesBound
import com.davils.kredis.timeseries.option.SeriesLabels
import com.davils.kredis.timeseries.option.SeriesOptions
import com.davils.kredis.timeseries.option.SeriesRange
import com.davils.kredis.timeseries.option.SeriesTimestamp
import kotlin.time.Instant

internal object SeriesArguments {
    private const val NOW: String = "*"
    private const val EARLIEST: String = "-"
    private const val LATEST: String = "+"

    fun CommandBuilder.seriesOptions(options: SeriesOptions) {
        options.retention?.let { retention -> option("RETENTION", retention.inWholeMilliseconds) }
        options.encoding?.let { encoding -> tokens("ENCODING", encoding.token) }
        options.chunkSize?.let { size -> option("CHUNK_SIZE", size) }
        options.duplicatePolicy?.let { policy -> tokens("DUPLICATE_POLICY", policy.token) }
        if (options.labels.isEmpty()) return
        token("LABELS")
        options.labels.forEach { (name, value) -> tokens(name, value) }
    }

    fun CommandBuilder.sampleTime(timestamp: SeriesTimestamp) {
        when (timestamp) {
            SeriesTimestamp.Now -> token(NOW)
            is SeriesTimestamp.At -> millis(timestamp.instant)
        }
    }

    fun CommandBuilder.bound(bound: SeriesBound) {
        when (bound) {
            SeriesBound.Earliest -> token(EARLIEST)
            SeriesBound.Latest -> token(LATEST)
            is SeriesBound.At -> millis(bound.instant)
        }
    }

    fun CommandBuilder.seriesRange(range: SeriesRange) {
        bound(range.from)
        bound(range.to)
        if (range.isLatest) token("LATEST")
        if (range.timestamps.isNotEmpty()) {
            token("FILTER_BY_TS")
            range.timestamps.forEach { instant -> millis(instant) }
        }
        range.values?.let { values ->
            token("FILTER_BY_VALUE")
            number(values.start)
            number(values.endInclusive)
        }
        withLabels(range.labels)
        range.count?.let { count -> option("COUNT", count) }
        aggregation(range)
        val filters = range.filters ?: return
        matching(filters)
        range.group?.let { group -> tokens("GROUPBY", group.label, "REDUCE", group.reducer.token) }
    }

    fun CommandBuilder.withLabels(labels: SeriesLabels) {
        when (labels) {
            SeriesLabels.None -> {
                return
            }

            SeriesLabels.All -> {
                token("WITHLABELS")
            }

            is SeriesLabels.Selected -> {
                token("SELECTED_LABELS")
                labels.names.forEach(::token)
            }
        }
    }

    fun CommandBuilder.matching(filters: List<SeriesFilter>) {
        token("FILTER")
        filters.forEach { filter -> token(filter.text) }
    }

    fun CommandBuilder.millis(instant: Instant) {
        number(instant.toEpochMilliseconds())
    }

    private fun CommandBuilder.aggregation(range: SeriesRange) {
        val buckets = range.buckets ?: return
        tokens("AGGREGATION", buckets.aggregation.token)
        number(buckets.bucket.inWholeMilliseconds)
        if (buckets.isEmptyIncluded) token("EMPTY")
    }

    private fun CommandBuilder.option(name: String, value: Long) {
        token(name)
        number(value)
    }

    private fun CommandBuilder.tokens(vararg words: String) {
        words.forEach(::token)
    }
}
