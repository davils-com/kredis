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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.timeseries.model.Series
import com.davils.kredis.timeseries.model.SeriesInfo
import com.davils.kredis.timeseries.model.SeriesLatest
import com.davils.kredis.timeseries.model.SeriesRule
import com.davils.kredis.timeseries.model.SeriesSample
import com.davils.kredis.timeseries.option.SeriesAggregation
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal object SeriesDecoders {
    private const val SAMPLE: String = "a sample"
    private const val SAMPLES: String = "samples"
    private const val SERIES: String = "series"
    private const val KEYS: String = "keys"
    private const val TIMESTAMPS: String = "timestamps or failures"
    private const val INFO: String = "the info of a series"
    private const val TOTAL: String = "totalSamples"
    private const val FIRST: String = "firstTimestamp"
    private const val LAST: String = "lastTimestamp"
    private const val RETENTION: String = "retentionTime"
    private const val LABELS: String = "labels"
    private const val RULES: String = "rules"
    private const val RULE_PARTS: Int = 3
    private const val PAIR: Int = 2

    val timestamp: Decoder<Instant> = Decoders.mapped(Decoders.integer, Instant::fromEpochMilliseconds)

    val timestamps: Decoder<List<Outcome<Instant, ClientFailure>>> = Decoder(::timestampsOf)

    val latest: Decoder<SeriesSample?> = Decoder(::latestOf)

    val samples: Decoder<List<SeriesSample>> = Decoder(::samplesOf)

    val latests: Decoder<List<SeriesLatest>> = Decoder(::latestsOf)

    val series: Decoder<List<Series>> = Decoder(::seriesOf)

    val keys: Decoder<List<Key>> = Decoder(::keysOf)

    val info: Decoder<SeriesInfo> = Decoder(::infoOf)

    private fun timestampsOf(reply: Reply): DecodeResult<List<Outcome<Instant, ClientFailure>>> {
        val read = Decoders.itemsOf(reply)?.map(::timestampOrFailure)
        return Scalars.resultOf(read?.let(Scalars::allOf), TIMESTAMPS, reply)
    }

    private fun timestampOrFailure(reply: Reply): Outcome<Instant, ClientFailure>? {
        val error = reply as? Reply.Error
        if (error != null) return Outcome.Failure(ClientFailure.Server(code = error.code, detail = error.text))
        val millis = (reply as? Reply.Integer)?.value
        return millis?.let { found -> Outcome.Success(Instant.fromEpochMilliseconds(found)) }
    }

    private fun keysOf(reply: Reply): DecodeResult<List<Key>> {
        val read = Decoders.itemsOf(reply)?.map(Scalars::keyOf)
        return Scalars.resultOf(read?.let(Scalars::allOf), KEYS, reply)
    }

    private fun latestOf(reply: Reply): DecodeResult<SeriesSample?> {
        val items = Decoders.itemsOf(reply)
        if (items?.isEmpty() == true) return Decoders.decoded(null)
        return Scalars.resultOf(sampleOf(reply), SAMPLE, reply)
    }

    private fun samplesOf(reply: Reply): DecodeResult<List<SeriesSample>> =
        Scalars.resultOf(sampleListOf(reply), SAMPLES, reply)

    private fun latestsOf(reply: Reply): DecodeResult<List<SeriesLatest>> {
        val read = Scalars.keyedOf(reply)?.map { (key, parts) -> latestEntryOf(key, parts) }
        return Scalars.resultOf(read?.let(Scalars::allOf), SERIES, reply)
    }

    private fun latestEntryOf(key: Reply, parts: List<Reply>): SeriesLatest? {
        val name = Scalars.keyOf(key)
        val labels = parts.firstOrNull()?.let(Scalars::labelsOf)
        val sample = parts.lastOrNull()?.let(::optionalSampleOf)
        val isComplete = parts.size == PAIR && name != null && labels != null && sample != null
        if (!isComplete) return null
        return SeriesLatest(key = name, labels = labels, sample = sample.sample)
    }

    private fun optionalSampleOf(reply: Reply): Optional? {
        val items = Decoders.itemsOf(reply) ?: return null
        return Optional(null).takeIf { items.isEmpty() } ?: sampleOf(reply)?.let(::Optional)
    }

    private fun seriesOf(reply: Reply): DecodeResult<List<Series>> {
        val read = Scalars.keyedOf(reply)?.map { (key, parts) -> seriesEntryOf(key, parts) }
        return Scalars.resultOf(read?.let(Scalars::allOf), SERIES, reply)
    }

    private fun seriesEntryOf(key: Reply, parts: List<Reply>): Series? {
        val name = Scalars.keyOf(key)
        val labels = parts.firstOrNull()?.let(Scalars::labelsOf)
        val samples = parts.lastOrNull()?.let(::sampleListOf)
        val isComplete = parts.size >= PAIR && name != null && labels != null && samples != null
        if (!isComplete) return null
        return Series(key = name, labels = labels, samples = samples)
    }

    private fun sampleListOf(reply: Reply): List<SeriesSample>? {
        val items = Decoders.itemsOf(reply) ?: return null
        return Scalars.allOf(items.map(::sampleOf))
    }

    private fun sampleOf(reply: Reply): SeriesSample? {
        val parts = Decoders.itemsOf(reply).orEmpty()
        val pair = parts.takeIf { found -> found.size == PAIR }
        val timestamp = (pair?.first() as? Reply.Integer)?.value
        val value = pair?.let { found -> Scalars.doubleOf(found.last()) }
        if (timestamp == null || value == null) return null
        return SeriesSample(Instant.fromEpochMilliseconds(timestamp), value)
    }

    private fun infoOf(reply: Reply): DecodeResult<SeriesInfo> {
        val fields = Scalars.fieldsOf(reply).orEmpty()
        val labels = fields[LABELS]?.let(Scalars::labelsOf)
        val rules = fields[RULES]?.let(::rulesOf)
        val counts = countsOf(fields)
        val info = Scalars.both(labels, rules)?.let { (found, read) -> counts?.infoWith(found, read) }
        return Scalars.resultOf(info, INFO, reply)
    }

    private fun countsOf(fields: Map<String, Reply>): Counts? {
        val total = fields[TOTAL]?.let(Scalars::longOf)
        val retention = fields[RETENTION]?.let(Scalars::longOf)
        val first = fields[FIRST]?.let(Scalars::longOf)
        val last = fields[LAST]?.let(Scalars::longOf)
        val isComplete = total != null && retention != null && first != null && last != null
        if (!isComplete) return null
        return Counts(total = total, first = first, last = last, retention = retention)
    }

    private fun rulesOf(reply: Reply): List<SeriesRule>? {
        val keyed = Scalars.keyedOf(reply) ?: return null
        return Scalars.allOf(keyed.map { (destination, parts) -> ruleOf(destination, parts) })
    }

    private fun ruleOf(destination: Reply, parts: List<Reply>): SeriesRule? {
        val key = Scalars.keyOf(destination)
        val bucket = parts.firstOrNull()?.let(Scalars::longOf)
        val token = parts.getOrNull(1)?.let(Scalars::textOf)
        val aggregation = token?.let(SeriesAggregation::of)
        val isComplete = parts.size == RULE_PARTS && key != null && bucket != null && aggregation != null
        if (!isComplete) return null
        return SeriesRule(destination = key, bucket = bucket.milliseconds, aggregation = aggregation)
    }

    private data class Optional(val sample: SeriesSample?)

    private class Counts(val total: Long, val first: Long, val last: Long, val retention: Long) {
        fun infoWith(labels: Map<String, String>, rules: List<SeriesRule>): SeriesInfo = SeriesInfo(
            totalSamples = total,
            firstTimestamp = Instant.fromEpochMilliseconds(first).takeIf { total > 0 },
            lastTimestamp = Instant.fromEpochMilliseconds(last).takeIf { total > 0 },
            retention = retention.milliseconds,
            labels = labels,
            rules = rules,
        )
    }
}
