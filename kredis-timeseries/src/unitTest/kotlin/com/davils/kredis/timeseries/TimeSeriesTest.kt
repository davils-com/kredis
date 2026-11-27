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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.timeseries.filter.equalTo
import com.davils.kredis.timeseries.filter.present
import com.davils.kredis.timeseries.fixture.AT
import com.davils.kredis.timeseries.fixture.BEFORE_EPOCH
import com.davils.kredis.timeseries.fixture.KEY
import com.davils.kredis.timeseries.fixture.MILLIS
import com.davils.kredis.timeseries.fixture.OTHER
import com.davils.kredis.timeseries.fixture.built
import com.davils.kredis.timeseries.fixture.codes
import com.davils.kredis.timeseries.fixture.list
import com.davils.kredis.timeseries.fixture.number
import com.davils.kredis.timeseries.fixture.wordsOf
import com.davils.kredis.timeseries.model.SeriesSample
import com.davils.kredis.timeseries.option.SeriesAggregation
import com.davils.kredis.timeseries.option.SeriesBound
import com.davils.kredis.timeseries.option.SeriesDuplicatePolicy
import com.davils.kredis.timeseries.option.SeriesEncoding
import com.davils.kredis.timeseries.option.SeriesLabels
import com.davils.kredis.timeseries.option.SeriesTimestamp
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val CHUNK: Long = 128
private const val HALF: Double = 0.5
private const val TEN: Long = 10
private const val RETENTION: String = "RETENTION"
private const val LABELS: String = "LABELS"
private const val FILTER: String = "FILTER"
private const val REGION_EU: String = "region=eu"
private const val REGION: String = "region"
private const val EU: String = "eu"
private const val KIND: String = "kind"
private const val KIND_PRESENT: String = "kind!="
private const val AGGREGATION: String = "AGGREGATION"
private const val CHUNK_SIZE: String = "CHUNK_SIZE"
private const val DUPLICATE_POLICY: String = "DUPLICATE_POLICY"
private const val TIMESTAMP: String = "TIMESTAMP"
private const val LATEST: String = "LATEST"
private const val MRANGE: String = "TS.MRANGE"
private const val CREATE: String = "TS.CREATE"

private val FILTERS = listOf(REGION equalTo EU, present(KIND))

class TimeSeriesTest : FunSpec({
    context("creating and altering a series") {
        test("sends every option") {
            val create = TimeSeries.create(KEY) {
                retention = 1.minutes
                encoding = SeriesEncoding.Uncompressed
                chunkSize = CHUNK
                duplicatePolicy = SeriesDuplicatePolicy.Last
                label(name = REGION, value = EU)
            }
            val alter = TimeSeries.alter(KEY) {
                retention = 1.minutes
                label(name = REGION, value = EU)
            }

            wordsOf(create) shouldBe listOf(
                CREATE, "k", RETENTION, "60000", "ENCODING", "UNCOMPRESSED", CHUNK_SIZE, "128",
                DUPLICATE_POLICY, "LAST", LABELS, REGION, EU,
            )
            wordsOf(alter) shouldBe listOf("TS.ALTER", "k", RETENTION, "60000", LABELS, REGION, EU)
            wordsOf(TimeSeries.create(KEY)) shouldBe listOf(CREATE, "k")
            alter.built().safety shouldBe Safety.Idempotent
        }

        test("refuses invalid options and an encoding it cannot change") {
            TimeSeries.create(KEY) { chunkSize = 1 }.codes() shouldBe listOf(ViolationCodes.INVALID_CHUNK_SIZE)
            TimeSeries.alter(KEY) { encoding = SeriesEncoding.Compressed }.codes() shouldBe
                listOf(ViolationCodes.NOT_APPLICABLE)
        }

        test("refuses a label that would add an option") {
            TimeSeries
                .create(
                    KEY,
                ) { label(name = REGION, value = RETENTION) }
                .codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
            TimeSeries
                .create(
                    KEY,
                ) { label(name = "labels", value = EU) }
                .codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
        }
    }

    context("writing samples") {
        test("sends timestamps, values and policies") {
            mapOf(
                TimeSeries.add(KEY, HALF) to listOf("TS.ADD", "k", "*", "0.5"),
                TimeSeries.add(
                    key = KEY,
                    value = HALF,
                    timestamp = SeriesTimestamp.At(AT),
                    onDuplicate = SeriesDuplicatePolicy.Sum,
                ) to listOf("TS.ADD", "k", "1000", "0.5", "ON_DUPLICATE", "SUM"),
                TimeSeries.addMany(listOf(KEY to SeriesSample(AT, HALF), OTHER to SeriesSample(AT, 1.0))) to
                    listOf("TS.MADD", "k", "1000", "0.5", "o", "1000", "1.0"),
                TimeSeries.increment(KEY, HALF) to listOf("TS.INCRBY", "k", "0.5", TIMESTAMP, "*"),
                TimeSeries.decrement(KEY, HALF, SeriesTimestamp.At(AT)) to
                    listOf("TS.DECRBY", "k", "0.5", TIMESTAMP, "1000"),
                TimeSeries.decrement(KEY, HALF) to listOf("TS.DECRBY", "k", "0.5", TIMESTAMP, "*"),
                TimeSeries.delete(KEY, from = SeriesBound.Earliest, to = SeriesBound.At(AT)) to
                    listOf("TS.DEL", "k", "-", "1000"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
        }

        test("refuses NaN and timestamps before the epoch") {
            TimeSeries.add(KEY, Double.NaN, SeriesTimestamp.At(BEFORE_EPOCH)).codes() shouldBe
                listOf(ViolationCodes.INVALID_NUMBER, ViolationCodes.INVALID_TIMESTAMP)
            TimeSeries.increment(KEY, Double.NaN).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            TimeSeries.addMany(listOf(KEY to SeriesSample(BEFORE_EPOCH, Double.NaN))).codes() shouldBe
                listOf(ViolationCodes.INVALID_NUMBER, ViolationCodes.INVALID_TIMESTAMP)
            TimeSeries.delete(KEY, from = SeriesBound.At(BEFORE_EPOCH), to = SeriesBound.Latest).codes() shouldBe
                listOf(ViolationCodes.INVALID_TIMESTAMP)
        }

        test("checks the number of samples at the limit and one past it") {
            val samples = List(Limits.MAX_SAMPLES) { KEY to SeriesSample(AT, HALF) }

            TimeSeries.addMany(samples).isSuccess shouldBe true
            TimeSeries.addMany(samples + samples.first()).codes() shouldBe listOf(ViolationCodes.TOO_MANY)
            TimeSeries.addMany(emptyList()).codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }

        test("reads a failure for every sample the server refused") {
            val fake = FakeCommands { list(number(MILLIS), Reply.Error("ERR TSDB")) }
            val command = TimeSeries.addMany(listOf(KEY to SeriesSample(AT, HALF), OTHER to SeriesSample(AT, HALF)))

            val outcome = fake.execute(command.built())

            val timestamps = outcome.shouldBeInstanceOf<Outcome.Success<List<Outcome<*, *>>>>().value
            timestamps.first() shouldBe Outcome.Success(AT)
            timestamps.last().isFailure shouldBe true
        }
    }

    context("reading samples") {
        test("sends every option of a range") {
            val range = TimeSeries.range(KEY, isReversed = true) {
                isLatest = true
                timestamps(AT)
                values(0.0..1.0)
                count = TEN
                aggregate(SeriesAggregation.Average, 1.seconds, isEmptyIncluded = true)
            }

            wordsOf(range) shouldBe listOf(
                "TS.REVRANGE", "k", "-", "+", LATEST, "FILTER_BY_TS", "1000", "FILTER_BY_VALUE", "0.0", "1.0",
                "COUNT", "10", AGGREGATION, "avg", "1000", "EMPTY",
            )
            wordsOf(TimeSeries.range(KEY)) shouldBe listOf("TS.RANGE", "k", "-", "+")
            wordsOf(TimeSeries.range(KEY) { aggregate(SeriesAggregation.Sum, 1.seconds) }) shouldBe
                listOf("TS.RANGE", "k", "-", "+", AGGREGATION, "sum", "1000")
        }

        test("sends filters, labels and groups of many series") {
            val grouped = TimeSeries.ranges(FILTERS, isReversed = true) {
                labels = SeriesLabels.Selected(listOf(KIND))
                groupBy(REGION, SeriesAggregation.Max)
            }

            wordsOf(grouped) shouldBe listOf(
                "TS.MREVRANGE", "-", "+", "SELECTED_LABELS", KIND, FILTER, REGION_EU, KIND_PRESENT,
                "GROUPBY", REGION, "REDUCE", "max",
            )
            wordsOf(TimeSeries.ranges(FILTERS) { labels = SeriesLabels.All }) shouldBe
                listOf(MRANGE, "-", "+", "WITHLABELS", FILTER, REGION_EU, KIND_PRESENT)
            wordsOf(TimeSeries.latestOf(FILTERS, isLatest = true)) shouldBe
                listOf("TS.MGET", LATEST, FILTER, REGION_EU, KIND_PRESENT)
            wordsOf(TimeSeries.latestOf(FILTERS, labels = SeriesLabels.All)) shouldBe
                listOf("TS.MGET", "WITHLABELS", FILTER, REGION_EU, KIND_PRESENT)
            wordsOf(TimeSeries.latest(KEY, isLatest = true)) shouldBe listOf("TS.GET", "k", LATEST)
            wordsOf(TimeSeries.latest(KEY)) shouldBe listOf("TS.GET", "k")
            wordsOf(TimeSeries.keys(FILTERS)) shouldBe listOf("TS.QUERYINDEX", REGION_EU, KIND_PRESENT)
            wordsOf(TimeSeries.ranges(listOf(REGION equalTo EU))) shouldBe listOf(MRANGE, "-", "+", FILTER, REGION_EU)
        }

        test("refuses filters that match nothing on their own") {
            TimeSeries.latestOf(listOf(present(KIND))).codes() shouldBe listOf(ViolationCodes.INVALID_FILTER)
            TimeSeries.keys(emptyList()).codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }

        test("refuses a selected label that would become a keyword") {
            val selected = SeriesLabels.Selected(listOf(FILTER))

            TimeSeries.ranges(FILTERS) { labels = selected }.codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
            TimeSeries.latestOf(FILTERS, labels = selected).codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
            TimeSeries.ranges(FILTERS) { groupBy("reduce", SeriesAggregation.Sum) }.codes() shouldBe
                listOf(ViolationCodes.INVALID_LABEL)
        }

        test("checks the number of filters at the limit and one past it") {
            val filters = List(Limits.MAX_FILTERS) { REGION equalTo EU }

            TimeSeries.keys(filters).isSuccess shouldBe true
            TimeSeries.keys(filters + filters.first()).codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }
    }

    context("describing a series and its rules") {
        test("sends the keys and the aggregation") {
            val rule = TimeSeries.createRule(
                source = KEY,
                destination = OTHER,
                aggregation = SeriesAggregation.TimeWeightedAverage,
                bucket = 1.seconds,
            )

            wordsOf(TimeSeries.info(KEY)) shouldBe listOf("TS.INFO", "k")
            wordsOf(rule) shouldBe listOf("TS.CREATERULE", "k", "o", AGGREGATION, "twa", "1000")
            wordsOf(TimeSeries.deleteRule(source = KEY, destination = OTHER)) shouldBe listOf("TS.DELETERULE", "k", "o")
            rule.built().keys shouldBe listOf(KEY, OTHER)
        }

        test("refuses a rule without a bucket") {
            val rule = TimeSeries.createRule(
                source = KEY,
                destination = Key.of(LABELS),
                aggregation = SeriesAggregation.Sum,
                bucket = Duration.ZERO,
            )

            rule.codes() shouldBe listOf(ViolationCodes.INVALID_BUCKET)
        }
    }
})
