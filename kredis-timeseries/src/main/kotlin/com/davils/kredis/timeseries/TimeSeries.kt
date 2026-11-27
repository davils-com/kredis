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

package com.davils.kredis.timeseries

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.command.commandOf
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.timeseries.filter.SeriesFilter
import com.davils.kredis.timeseries.internal.Rule
import com.davils.kredis.timeseries.internal.Sample
import com.davils.kredis.timeseries.internal.Samples
import com.davils.kredis.timeseries.internal.Selection
import com.davils.kredis.timeseries.internal.SeriesArguments.bound
import com.davils.kredis.timeseries.internal.SeriesArguments.matching
import com.davils.kredis.timeseries.internal.SeriesArguments.millis
import com.davils.kredis.timeseries.internal.SeriesArguments.sampleTime
import com.davils.kredis.timeseries.internal.SeriesArguments.seriesOptions
import com.davils.kredis.timeseries.internal.SeriesArguments.seriesRange
import com.davils.kredis.timeseries.internal.SeriesArguments.withLabels
import com.davils.kredis.timeseries.internal.SeriesDecoders
import com.davils.kredis.timeseries.internal.Span
import com.davils.kredis.timeseries.model.Series
import com.davils.kredis.timeseries.model.SeriesInfo
import com.davils.kredis.timeseries.model.SeriesLatest
import com.davils.kredis.timeseries.model.SeriesSample
import com.davils.kredis.timeseries.option.SeriesAggregation
import com.davils.kredis.timeseries.option.SeriesBound
import com.davils.kredis.timeseries.option.SeriesDuplicatePolicy
import com.davils.kredis.timeseries.option.SeriesLabels
import com.davils.kredis.timeseries.option.SeriesOptionsBuilder
import com.davils.kredis.timeseries.option.SeriesRangeBuilder
import com.davils.kredis.timeseries.option.SeriesTimestamp
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * The commands of the time series of Redis. Every key, label and value travels as one argument, and every label and
 * filter is checked so that no input can add an option, a label or a condition to a command. A command whose input
 * is invalid is never built: its outcome is a `ClientFailure.Invalid` that reports every problem at once, under the
 * codes of [ViolationCodes]. Timestamps and durations travel in whole milliseconds; a fraction of a millisecond is
 * dropped.
 *
 * @since 1.0.0
 */
public object TimeSeries {
    private const val SUBJECT: String = "time series"

    /**
     * Creates a series through `TS.CREATE`.
     *
     * @param key the key of the series.
     * @param configure describes the series.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun create(
        key: Key,
        configure: SeriesOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<Unit>, ClientFailure> {
        val builder = SeriesOptionsBuilder(isCreating = true)
        builder.configure()
        return builder.commandOf { options ->
            command("TS.CREATE", Decoders.ok) {
                key(key)
                seriesOptions(options)
            }
        }
    }

    /**
     * Changes a series through `TS.ALTER`; labels, when given, replace every label of the series.
     *
     * @param key the key of the series.
     * @param configure describes the changes; an encoding is refused.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun alter(key: Key, configure: SeriesOptionsBuilder.() -> Unit): Outcome<Command<Unit>, ClientFailure> {
        val builder = SeriesOptionsBuilder(isCreating = false)
        builder.configure()
        return builder.commandOf { options ->
            command("TS.ALTER", Decoders.ok, Safety.Idempotent) {
                key(key)
                seriesOptions(options)
            }
        }
    }

    /**
     * Adds a sample through `TS.ADD`, creating the series when it is missing.
     *
     * @param key the key of the series.
     * @param value the value, not NaN.
     * @param timestamp the timestamp, not before the epoch; the clock of the server by default.
     * @param onDuplicate what to do when the series holds the timestamp already, or `null` for its policy.
     * @return the command, whose value is the timestamp of the sample, or why the input is invalid.
     * @since 1.0.0
     */
    public fun add(
        key: Key,
        value: Double,
        timestamp: SeriesTimestamp = SeriesTimestamp.Now,
        onDuplicate: SeriesDuplicatePolicy? = null,
    ): Outcome<Command<Instant>, ClientFailure> = checked(SUBJECT, Sample(value, timestamp)) { sample ->
        command("TS.ADD", SeriesDecoders.timestamp) {
            key(key)
            sampleTime(sample.timestamp)
            number(sample.value)
            onDuplicate?.let { policy ->
                token("ON_DUPLICATE")
                token(policy.token)
            }
        }
    }

    /**
     * Adds samples to existing series through `TS.MADD`.
     *
     * @param samples the key of a series and its sample, 1 to [Limits.MAX_SAMPLES] of them; no value may be NaN and
     *   no timestamp may lie before the epoch.
     * @return the command, whose value tells for every sample its timestamp or why the server refused it, or why the
     *   input is invalid.
     * @since 1.0.0
     */
    public fun addMany(
        samples: List<Pair<Key, SeriesSample>>,
    ): Outcome<Command<List<Outcome<Instant, ClientFailure>>>, ClientFailure> =
        checked(SUBJECT, Samples(samples)) { input ->
            command("TS.MADD", SeriesDecoders.timestamps) {
                input.samples.forEach { (key, sample) ->
                    key(key)
                    millis(sample.timestamp)
                    number(sample.value)
                }
            }
        }

    /**
     * Increases the latest value of a series through `TS.INCRBY`, creating the series when it is missing; running it
     * twice increases it twice.
     *
     * @param key the key of the series.
     * @param by the increment, not NaN.
     * @param timestamp the timestamp of the new value, not before the epoch; the clock of the server by default.
     * @return the command, whose value is the timestamp of the sample, or why the input is invalid.
     * @since 1.0.0
     */
    public fun increment(
        key: Key,
        by: Double,
        timestamp: SeriesTimestamp = SeriesTimestamp.Now,
    ): Outcome<Command<Instant>, ClientFailure> = changed(name = "TS.INCRBY", key = key, by = by, timestamp = timestamp)

    /**
     * Decreases the latest value of a series through `TS.DECRBY`, creating the series when it is missing; running it
     * twice decreases it twice.
     *
     * @param key the key of the series.
     * @param by the decrement, not NaN.
     * @param timestamp the timestamp of the new value, not before the epoch; the clock of the server by default.
     * @return the command, whose value is the timestamp of the sample, or why the input is invalid.
     * @since 1.0.0
     */
    public fun decrement(
        key: Key,
        by: Double,
        timestamp: SeriesTimestamp = SeriesTimestamp.Now,
    ): Outcome<Command<Instant>, ClientFailure> = changed(name = "TS.DECRBY", key = key, by = by, timestamp = timestamp)

    /**
     * Deletes the samples between two timestamps through `TS.DEL`.
     *
     * @param key the key of the series.
     * @param from the earliest timestamp deleted, not before the epoch.
     * @param to the latest timestamp deleted, not before the epoch.
     * @return the command, whose value is the number of deleted samples, or why the input is invalid.
     * @since 1.0.0
     */
    public fun delete(key: Key, from: SeriesBound, to: SeriesBound): Outcome<Command<Long>, ClientFailure> =
        checked(SUBJECT, Span(from, to)) { span ->
            command("TS.DEL", Decoders.integer, Safety.Idempotent) {
                key(key)
                bound(span.from)
                bound(span.to)
            }
        }

    /**
     * Reads the latest sample of a series through `TS.GET`.
     *
     * @param key the key of the series.
     * @param isLatest whether the latest, still open bucket of a compacted series is reported.
     * @return the command, whose value is `null` for an empty series.
     * @since 1.0.0
     */
    public fun latest(key: Key, isLatest: Boolean = false): Command<SeriesSample?> =
        command("TS.GET", SeriesDecoders.latest, Safety.ReadOnly) {
            key(key)
            if (isLatest) token("LATEST")
        }

    /**
     * Reads the latest sample of every series the filters select through `TS.MGET`.
     *
     * @param filters the filters, 1 to [Limits.MAX_FILTERS], at least one of which selects series on its own.
     * @param labels which labels are reported.
     * @param isLatest whether the latest, still open bucket of a compacted series is reported.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun latestOf(
        filters: List<SeriesFilter>,
        labels: SeriesLabels = SeriesLabels.None,
        isLatest: Boolean = false,
    ): Outcome<Command<List<SeriesLatest>>, ClientFailure> = checked(SUBJECT, Selection(filters, labels)) { selection ->
        command("TS.MGET", SeriesDecoders.latests, Safety.ReadOnly) {
            if (isLatest) token("LATEST")
            withLabels(selection.labels)
            matching(selection.filters)
        }
    }

    /**
     * Reads the samples of a series through `TS.RANGE`, or through `TS.REVRANGE` from the latest sample down.
     *
     * @param key the key of the series.
     * @param from the earliest timestamp, not before the epoch.
     * @param to the latest timestamp, not before the epoch.
     * @param isReversed whether the samples come from the latest down.
     * @param configure describes the range; labels and groups are refused.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun range(
        key: Key,
        from: SeriesBound = SeriesBound.Earliest,
        to: SeriesBound = SeriesBound.Latest,
        isReversed: Boolean = false,
        configure: SeriesRangeBuilder.() -> Unit = {},
    ): Outcome<Command<List<SeriesSample>>, ClientFailure> {
        val builder = SeriesRangeBuilder(from = from, to = to, filters = null)
        builder.configure()
        val name = nameOf(forward = "TS.RANGE", backward = "TS.REVRANGE", isReversed = isReversed)
        return builder.commandOf { range ->
            command(name, SeriesDecoders.samples, Safety.ReadOnly) {
                key(key)
                seriesRange(range)
            }
        }
    }

    /**
     * Reads the samples of every series the filters select through `TS.MRANGE`, or through `TS.MREVRANGE` from the
     * latest sample down.
     *
     * @param filters the filters, 1 to [Limits.MAX_FILTERS], at least one of which selects series on its own.
     * @param from the earliest timestamp, not before the epoch.
     * @param to the latest timestamp, not before the epoch.
     * @param isReversed whether the samples come from the latest down.
     * @param configure describes the range.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun ranges(
        filters: List<SeriesFilter>,
        from: SeriesBound = SeriesBound.Earliest,
        to: SeriesBound = SeriesBound.Latest,
        isReversed: Boolean = false,
        configure: SeriesRangeBuilder.() -> Unit = {},
    ): Outcome<Command<List<Series>>, ClientFailure> {
        val builder = SeriesRangeBuilder(from = from, to = to, filters = filters)
        builder.configure()
        val name = nameOf(forward = "TS.MRANGE", backward = "TS.MREVRANGE", isReversed = isReversed)
        return builder.commandOf { range ->
            command(name, SeriesDecoders.series, Safety.ReadOnly) { seriesRange(range) }
        }
    }

    /**
     * Lists the keys of every series the filters select through `TS.QUERYINDEX`.
     *
     * @param filters the filters, 1 to [Limits.MAX_FILTERS], at least one of which selects series on its own.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun keys(filters: List<SeriesFilter>): Outcome<Command<List<Key>>, ClientFailure> =
        checked(SUBJECT, Selection(filters)) { selection ->
            command("TS.QUERYINDEX", SeriesDecoders.keys, Safety.ReadOnly) {
                selection.filters.forEach { filter -> token(filter.text) }
            }
        }

    /**
     * Describes a series through `TS.INFO`.
     *
     * @param key the key of the series.
     * @return the command.
     * @since 1.0.0
     */
    public fun info(key: Key): Command<SeriesInfo> =
        command("TS.INFO", SeriesDecoders.info, Safety.ReadOnly) { key(key) }

    /**
     * Adds a compaction rule through `TS.CREATERULE`.
     *
     * @param source the key of the series the rule reads.
     * @param destination the key of the series the rule writes.
     * @param aggregation how the samples of a bucket are combined.
     * @param bucket the length of a bucket, at least a millisecond.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun createRule(
        source: Key,
        destination: Key,
        aggregation: SeriesAggregation,
        bucket: Duration,
    ): Outcome<Command<Unit>, ClientFailure> = checked(SUBJECT, Rule(bucket)) { rule ->
        command("TS.CREATERULE", Decoders.ok) {
            key(source)
            key(destination)
            token("AGGREGATION")
            token(aggregation.token)
            number(rule.bucket.inWholeMilliseconds)
        }
    }

    /**
     * Removes a compaction rule through `TS.DELETERULE`.
     *
     * @param source the key of the series the rule reads.
     * @param destination the key of the series the rule writes.
     * @return the command.
     * @since 1.0.0
     */
    public fun deleteRule(source: Key, destination: Key): Command<Unit> =
        command("TS.DELETERULE", Decoders.ok, Safety.Idempotent) {
            key(source)
            key(destination)
        }

    private fun changed(
        name: String,
        key: Key,
        by: Double,
        timestamp: SeriesTimestamp,
    ): Outcome<Command<Instant>, ClientFailure> = checked(SUBJECT, Sample(by, timestamp)) { sample ->
        command(name, SeriesDecoders.timestamp) {
            key(key)
            number(sample.value)
            token("TIMESTAMP")
            sampleTime(sample.timestamp)
        }
    }

    private fun nameOf(forward: String, backward: String, isReversed: Boolean): String =
        backward.takeIf { isReversed } ?: forward
}
