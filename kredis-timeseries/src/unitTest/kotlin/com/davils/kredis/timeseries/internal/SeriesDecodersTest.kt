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
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.timeseries.fixture.AT
import com.davils.kredis.timeseries.fixture.MILLIS
import com.davils.kredis.timeseries.fixture.bulk
import com.davils.kredis.timeseries.fixture.decimal
import com.davils.kredis.timeseries.fixture.decoded
import com.davils.kredis.timeseries.fixture.list
import com.davils.kredis.timeseries.fixture.map
import com.davils.kredis.timeseries.fixture.number
import com.davils.kredis.timeseries.fixture.rejectsAll
import com.davils.kredis.timeseries.model.Series
import com.davils.kredis.timeseries.model.SeriesInfo
import com.davils.kredis.timeseries.model.SeriesLatest
import com.davils.kredis.timeseries.model.SeriesRule
import com.davils.kredis.timeseries.model.SeriesSample
import com.davils.kredis.timeseries.option.SeriesAggregation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val LATER: Long = 2_000
private const val RETENTION: Long = 60_000
private const val VALUE: Double = 1.5
private const val KEY: String = "k"
private const val REGION: String = "region"
private const val EU: String = "eu"
private const val TOTAL: String = "totalSamples"
private const val FIRST: String = "firstTimestamp"
private const val LAST: String = "lastTimestamp"
private const val RETENTION_TIME: String = "retentionTime"
private const val LABELS: String = "labels"
private const val RULES: String = "rules"
private const val AVERAGE: String = "AVG"
private const val AGGREGATE: String = "agg"
private const val ERROR: String = "ERR TSDB: invalid value"

private val LATER_AT: Instant = Instant.fromEpochMilliseconds(LATER)
private val SAMPLE: SeriesSample = SeriesSample(AT, VALUE)
private val RAW_SAMPLE: Reply = list(number(MILLIS), bulk("1.5"))
private val TYPED_SAMPLE: Reply = list(number(MILLIS), decimal(VALUE))
private val STATUS_SAMPLE: Reply = list(number(MILLIS), Reply.Status("1.5"))
private val RULE: SeriesRule = SeriesRule(Key.of(AGGREGATE), 1.seconds, SeriesAggregation.Average)

private fun info(total: Long, first: Instant?, last: Instant?): SeriesInfo = SeriesInfo(
    totalSamples = total,
    firstTimestamp = first,
    lastTimestamp = last,
    retention = 1.minutes,
    labels = mapOf(REGION to EU),
    rules = listOf(RULE),
)

private fun fields(vararg extra: Pair<String, Reply>): Reply = map(
    TOTAL to number(0),
    FIRST to number(0),
    LAST to number(0),
    RETENTION_TIME to number(0),
    *extra,
)

class SeriesDecodersTest : FunSpec({
    context("timestamps") {
        test("are read with a failure per sample") {
            SeriesDecoders.timestamp.decode(number(MILLIS)) shouldBe decoded(AT)
            SeriesDecoders.timestamps.decode(list(number(MILLIS), Reply.Error(ERROR))) shouldBe decoded(
                listOf(
                    Outcome.Success(AT),
                    Outcome.Failure(ClientFailure.Server(code = ErrorCode.of(ERROR), detail = ERROR)),
                ),
            )
            SeriesDecoders.timestamps.rejectsAll(number(1), list(bulk("x")))
        }
    }

    context("samples") {
        test("are read from RESP2 texts and RESP3 numbers") {
            SeriesDecoders.latest.decode(RAW_SAMPLE) shouldBe decoded(SAMPLE)
            SeriesDecoders.latest.decode(TYPED_SAMPLE) shouldBe decoded(SAMPLE)
            SeriesDecoders.latest.decode(list()) shouldBe decoded(null)
            SeriesDecoders.samples.decode(list(RAW_SAMPLE, list(number(LATER), number(1)))) shouldBe
                decoded(listOf(SAMPLE, SeriesSample(LATER_AT, 1.0)))
        }

        test("are read from the simple strings RESP2 sends for values") {
            SeriesDecoders.latest.decode(STATUS_SAMPLE) shouldBe decoded(SAMPLE)
            SeriesDecoders.samples.decode(list(STATUS_SAMPLE)) shouldBe decoded(listOf(SAMPLE))
            SeriesDecoders.latest.rejectsAll(list(number(MILLIS), Reply.Status("many")))
        }

        test("are rejected when a sample is malformed") {
            SeriesDecoders.latest.rejectsAll(
                Reply.Nil,
                list(number(1)),
                list(bulk("x"), bulk("1")),
                list(number(1), bulk("x")),
            )
            SeriesDecoders.samples.rejectsAll(number(1), list(list(number(1))))
        }

        test("are values that never show their value") {
            SAMPLE shouldBe SeriesSample(AT, VALUE)
            SAMPLE shouldNotBe SeriesSample(AT, 1.0)
            SAMPLE shouldNotBe SeriesSample(LATER_AT, VALUE)
            SAMPLE shouldNotBe Any()
            SAMPLE.hashCode() shouldBe SeriesSample(AT, VALUE).hashCode()
            SAMPLE.toString() shouldNotContain "1.5"
        }
    }

    context("the latest samples of many series") {
        test("are read from RESP2 rows and RESP3 maps") {
            val flat = list(
                list(bulk(KEY), list(list(bulk(REGION), bulk(EU))), RAW_SAMPLE),
                list(bulk("e"), list(), list()),
            )
            val mapped = map(KEY to list(map(REGION to bulk(EU)), TYPED_SAMPLE))
            val expected = SeriesLatest(Key.of(KEY), mapOf(REGION to EU), SAMPLE)
            val empty = SeriesLatest(Key.of("e"), emptyMap(), null)

            SeriesDecoders.latests.decode(flat) shouldBe decoded(listOf(expected, empty))
            SeriesDecoders.latests.decode(mapped) shouldBe decoded(listOf(expected))
            expected shouldNotBe empty
            expected shouldNotBe SeriesLatest(Key.of("e"), mapOf(REGION to EU), SAMPLE)
            expected shouldNotBe SeriesLatest(Key.of(KEY), mapOf(REGION to EU), null)
            expected shouldNotBe Any()
            expected.hashCode() shouldBe SeriesLatest(Key.of(KEY), mapOf(REGION to EU), SAMPLE).hashCode()
            expected.toString() shouldBe "SeriesLatest(1 labels, isEmpty=false)"
        }

        test("are rejected when a row is malformed") {
            SeriesDecoders.latests.rejectsAll(
                number(1),
                list(number(1)),
                list(list(bulk(KEY), list())),
                list(list(bulk(KEY), number(1), RAW_SAMPLE)),
                list(list(bulk(KEY), list(), number(1))),
                list(list(bulk(KEY), list(), list(number(1)))),
                list(list(bulk(KEY), list(list(bulk(REGION))), RAW_SAMPLE)),
                map(KEY to number(1)),
            )
        }
    }

    context("the ranges of many series") {
        test("are read from RESP2 rows and RESP3 maps with metadata") {
            val flat = list(list(bulk(KEY), list(), list(RAW_SAMPLE)))
            val mapped = map(KEY to list(map(REGION to bulk(EU)), map("aggregators" to list()), list(TYPED_SAMPLE)))
            val plain = Series(Key.of(KEY), emptyMap(), listOf(SAMPLE))
            val labelled = Series(Key.of(KEY), mapOf(REGION to EU), listOf(SAMPLE))

            SeriesDecoders.series.decode(flat) shouldBe decoded(listOf(plain))
            SeriesDecoders.series.decode(mapped) shouldBe decoded(listOf(labelled))
            plain shouldNotBe labelled
            plain shouldNotBe Series(Key.of("e"), emptyMap(), listOf(SAMPLE))
            plain shouldNotBe Series(Key.of(KEY), emptyMap(), emptyList())
            plain shouldNotBe Any()
            plain.hashCode() shouldBe Series(Key.of(KEY), emptyMap(), listOf(SAMPLE)).hashCode()
            plain.toString() shouldBe "Series(0 labels, 1 samples)"
        }

        test("are rejected when a range is malformed") {
            SeriesDecoders.series.rejectsAll(
                number(1),
                list(list(bulk(KEY), list())),
                list(list(bulk(KEY), number(1), list())),
                list(list(bulk(KEY), list(), number(1))),
            )
        }
    }

    context("the keys of series") {
        test("are read as keys") {
            SeriesDecoders.keys.decode(list(bulk(KEY), Reply.Status("o"))) shouldBe
                decoded(listOf(Key.of(KEY), Key.of("o")))
            SeriesDecoders.keys.rejectsAll(number(1), list(number(1)))
        }
    }

    context("the info of a series") {
        test("is read from a RESP2 list") {
            val reply = list(
                bulk(TOTAL), number(2), bulk(FIRST), number(MILLIS), bulk(LAST), number(LATER),
                bulk(RETENTION_TIME), number(RETENTION), bulk(LABELS), list(list(bulk(REGION), bulk(EU))),
                bulk(RULES), list(list(bulk(AGGREGATE), number(MILLIS), bulk(AVERAGE), number(0))),
            )

            SeriesDecoders.info.decode(reply) shouldBe decoded(info(total = 2, first = AT, last = LATER_AT))
        }

        test("is read from a RESP3 map without samples") {
            val reply = map(
                TOTAL to number(0),
                FIRST to number(0),
                LAST to number(0),
                RETENTION_TIME to number(RETENTION),
                LABELS to map(REGION to bulk(EU)),
                RULES to map(AGGREGATE to list(number(MILLIS), bulk(AVERAGE), number(0))),
            )

            SeriesDecoders.info.decode(reply) shouldBe decoded(info(total = 0, first = null, last = null))
        }

        test("is rejected when a field is missing or malformed") {
            val labels = LABELS to map(REGION to bulk(EU))
            SeriesDecoders.info.rejectsAll(
                map(TOTAL to number(0)),
                map(TOTAL to number(0), FIRST to number(0)),
                map(TOTAL to number(0), FIRST to number(0), LAST to number(0)),
                fields(),
                fields(labels),
                fields(labels, RULES to number(1)),
                fields(labels, RULES to map(AGGREGATE to list(number(MILLIS), bulk("unknown"), number(0)))),
                fields(labels, RULES to map(AGGREGATE to list(number(MILLIS)))),
                fields(labels, RULES to map(AGGREGATE to list(bulk("x"), bulk(AVERAGE), number(0)))),
                map(TOTAL to bulk("many")),
                map(TOTAL to list()),
                map(TOTAL to number(0), RETENTION_TIME to number(0)),
                map(TOTAL to number(0), RETENTION_TIME to number(0), FIRST to number(0)),
                fields(RULES to list()),
                map(labels, RULES to list()),
                fields(labels, RULES to map(AGGREGATE to list())),
                fields(
                    labels,
                    RULES to Reply.Entries(
                        listOf(ReplyEntry(key = number(1), value = list(number(1), bulk(AVERAGE), number(0)))),
                    ),
                ),
                list(bulk(TOTAL)),
            )
        }

        test("is read with textual numbers") {
            val reply = list(
                bulk(TOTAL), bulk("2"), bulk(FIRST), number(MILLIS), bulk(LAST), number(LATER),
                bulk(RETENTION_TIME), number(RETENTION), bulk(LABELS), list(), bulk(RULES), list(),
            )
            val expected = SeriesInfo(
                totalSamples = 2,
                firstTimestamp = AT,
                lastTimestamp = LATER_AT,
                retention = 1.minutes,
                labels = emptyMap(),
                rules = emptyList(),
            )

            SeriesDecoders.info.decode(reply) shouldBe decoded(expected)
            expected shouldNotBe info(total = 2, first = AT, last = LATER_AT)
            expected shouldNotBe Any()
            expected.hashCode() shouldBe expected.hashCode()
            expected.toString() shouldBe "SeriesInfo(totalSamples=2, retention=1m, 0 labels, 0 rules)"
        }

        test("has rules that are values") {
            RULE shouldBe SeriesRule(Key.of(AGGREGATE), 1.seconds, SeriesAggregation.Average)
            RULE shouldNotBe SeriesRule(Key.of(AGGREGATE), 1.seconds, SeriesAggregation.Sum)
            RULE shouldNotBe Any()
            RULE.hashCode() shouldBe SeriesRule(Key.of(AGGREGATE), 1.seconds, SeriesAggregation.Average).hashCode()
            RULE.toString() shouldBe "SeriesRule(bucket=1s, aggregation=Average)"
        }
    }

    context("rows without parts") {
        test("are rejected") {
            val rows = list(list(bulk(KEY)))
            val numbered = Reply.Entries(listOf(ReplyEntry(key = number(1), value = list())))

            val numberedWithParts = Reply.Entries(listOf(ReplyEntry(key = number(1), value = list(list(), list()))))
            val untextual = list(list(number(1), list(), list()))

            SeriesDecoders.latests.rejectsAll(rows, numbered, numberedWithParts, untextual)
            SeriesDecoders.series.rejectsAll(rows, numbered, numberedWithParts, untextual)
        }
    }
})
