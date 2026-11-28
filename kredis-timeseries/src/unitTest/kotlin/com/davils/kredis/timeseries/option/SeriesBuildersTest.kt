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

import com.davils.kredis.timeseries.Limits
import com.davils.kredis.timeseries.ViolationCodes
import com.davils.kredis.timeseries.filter.equalTo
import com.davils.kredis.timeseries.fixture.AT
import com.davils.kredis.timeseries.fixture.BEFORE_EPOCH
import com.davils.kredis.timeseries.model.SeriesBuckets
import com.davils.kredis.timeseries.model.SeriesGroup
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val UNALIGNED: Long = 50
private const val REGION: String = "region"
private const val HIDDEN: String = "never-shown"
private const val HIGH: Double = 2.0

private fun options(isCreating: Boolean = true, configure: SeriesOptionsBuilder.() -> Unit = {}): SeriesOptionsBuilder {
    val builder = SeriesOptionsBuilder(isCreating)
    builder.configure()
    return builder
}

private fun range(isMany: Boolean, configure: SeriesRangeBuilder.() -> Unit = {}): SeriesRangeBuilder {
    val filters = listOf(REGION equalTo "eu").takeIf { isMany }
    val builder = SeriesRangeBuilder(from = SeriesBound.Earliest, to = SeriesBound.Latest, filters = filters)
    builder.configure()
    return builder
}

private fun SeriesOptionsBuilder.codes() = validate().violations.map { violation -> violation.code }

private fun SeriesRangeBuilder.codes() = validate().violations.map { violation -> violation.code }

class SeriesBuildersTest : FunSpec({
    context("the options of a series") {
        test("are empty by default and never show a label") {
            val built = options { label(name = REGION, value = HIDDEN) }.build()
            val empty = options().build()

            empty.retention shouldBe null
            empty.labels shouldBe emptyMap()
            empty.toString() shouldBe "SeriesOptions(retention=none, chunkSize=none, 0 labels)"
            built.toString() shouldNotContain HIDDEN
            built.encoding shouldBe null
            built.duplicatePolicy shouldBe null
        }

        test("report every problem at once") {
            val builder = options {
                retention = (-1).seconds
                chunkSize = UNALIGNED
                label(name = "a b", value = "c")
            }

            builder.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_DURATION,
                ViolationCodes.INVALID_CHUNK_SIZE,
                ViolationCodes.INVALID_LABEL,
            )
            options { retention = Duration.INFINITE }.codes() shouldBe listOf(ViolationCodes.INVALID_DURATION)
        }

        test("check the chunk size at its limits and one past them") {
            options { chunkSize = Limits.MIN_CHUNK_SIZE }.codes() shouldBe emptyList()
            options { chunkSize = Limits.MAX_CHUNK_SIZE }.codes() shouldBe emptyList()
            options { chunkSize = Limits.MIN_CHUNK_SIZE - 1 }.codes() shouldBe listOf(ViolationCodes.INVALID_CHUNK_SIZE)
            options { chunkSize = Limits.MAX_CHUNK_SIZE + 1 }.codes() shouldBe listOf(ViolationCodes.INVALID_CHUNK_SIZE)
        }

        test("check the labels at the limit and one past it") {
            val most = options { repeat(Limits.MAX_LABELS) { index -> label(name = "l$index", value = "v") } }
            val tooMany = options { repeat(Limits.MAX_LABELS + 1) { index -> label(name = "l$index", value = "v") } }
            val longest = "a".repeat(Limits.MAX_LABEL_LENGTH)

            most.codes() shouldBe emptyList()
            tooMany.codes() shouldBe listOf(ViolationCodes.TOO_MANY)
            options { label(name = longest, value = longest) }.codes() shouldBe emptyList()
            options { label(name = longest + "a", value = "v") }.codes() shouldBe listOf(ViolationCodes.INVALID_LABEL)
        }

        test("are frozen once they are built") {
            val builder = options()
            builder.build()

            shouldThrow<IllegalStateException> { builder.retention = 1.seconds }
            shouldThrow<IllegalStateException> { builder.label(name = REGION, value = "eu") }
        }
    }

    context("a range") {
        test("is described by its count, buckets and filters") {
            val aggregated = range(isMany = true) { aggregate(SeriesAggregation.Sum, 1.seconds) }

            val single = range(isMany = false).build()

            single.toString() shouldBe "SeriesRange(count=none, buckets=none, filters=none)"
            aggregated.build().toString() shouldContain "aggregation=Sum"
            val built = aggregated.build()
            built.filters?.size shouldBe 1
        }

        test("reports every problem at once") {
            val builder = range(isMany = true) {
                count = 0
                aggregate(SeriesAggregation.Sum, Duration.ZERO)
                values(HIGH..1.0)
                groupBy(REGION, SeriesAggregation.First)
                timestamps(BEFORE_EPOCH)
            }

            builder.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_COUNT,
                ViolationCodes.INVALID_BUCKET,
                ViolationCodes.INVALID_VALUE_RANGE,
                ViolationCodes.INVALID_REDUCER,
                ViolationCodes.INVALID_TIMESTAMP,
            )
            range(isMany = false) { values(Double.NaN..1.0) }.codes() shouldBe
                listOf(ViolationCodes.INVALID_VALUE_RANGE)
            range(isMany = false) { aggregate(SeriesAggregation.Sum, Duration.INFINITE) }.codes() shouldBe
                listOf(ViolationCodes.INVALID_BUCKET)
        }

        test("refuses labels and groups for a single series instead of dropping them") {
            val builder = range(isMany = false) {
                labels = SeriesLabels.All
                groupBy(REGION, SeriesAggregation.Sum)
            }

            builder.codes() shouldBe listOf(ViolationCodes.NOT_APPLICABLE, ViolationCodes.NOT_APPLICABLE)
        }

        test("checks the timestamps at the limit and one past it") {
            val most = range(isMany = false) { repeat(Limits.MAX_TIMESTAMPS) { timestamps(AT) } }
            val tooMany = range(isMany = false) { repeat(Limits.MAX_TIMESTAMPS + 1) { timestamps(AT) } }

            most.codes() shouldBe emptyList()
            tooMany.codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }

        test("checks the selected labels") {
            range(isMany = true) { labels = SeriesLabels.Selected(emptyList()) }.codes() shouldBe
                listOf(ViolationCodes.TOO_MANY)
            range(isMany = true) { labels = SeriesLabels.Selected(List(Limits.MAX_LABELS) { REGION }) }.codes() shouldBe
                emptyList()
            range(
                isMany = true,
            ) { labels = SeriesLabels.Selected(List(Limits.MAX_LABELS + 1) { REGION }) }.codes() shouldBe
                listOf(ViolationCodes.TOO_MANY)
            range(isMany = true) { labels = SeriesLabels.Selected(listOf("a=b")) }.codes() shouldBe
                listOf(ViolationCodes.INVALID_LABEL)
        }

        test("is frozen once it is built") {
            val builder = range(isMany = false)
            builder.build()

            shouldThrow<IllegalStateException> { builder.count = 1 }
            shouldThrow<IllegalStateException> { builder.values(0.0..1.0) }
        }
    }

    context("the parts of a range") {
        test("are values") {
            val buckets = SeriesBuckets(SeriesAggregation.Sum, 1.seconds, isEmptyIncluded = false)
            val group = SeriesGroup(REGION, SeriesAggregation.Sum)

            buckets shouldBe SeriesBuckets(SeriesAggregation.Sum, 1.seconds, isEmptyIncluded = false)
            buckets shouldNotBe SeriesBuckets(SeriesAggregation.Sum, 1.seconds, isEmptyIncluded = true)
            buckets.hashCode() shouldBe SeriesBuckets(
                SeriesAggregation.Sum,
                1.seconds,
                isEmptyIncluded = false,
            ).hashCode()
            group shouldBe SeriesGroup(REGION, SeriesAggregation.Sum)
            group shouldNotBe SeriesGroup(REGION, SeriesAggregation.Min)
            group shouldNotBe SeriesGroup("zone", SeriesAggregation.Sum)
            group shouldNotBe Any()
            buckets shouldNotBe Any()
            group.hashCode() shouldBe SeriesGroup(REGION, SeriesAggregation.Sum).hashCode()
            group.toString() shouldBe "SeriesGroup(label=region, reducer=Sum)"
        }

        test("name the bounds, the timestamps and the labels") {
            SeriesBound.At(AT) shouldBe SeriesBound.At(AT)
            SeriesBound.At(AT) shouldNotBe Any()
            SeriesBound.At(AT).hashCode() shouldBe AT.hashCode()
            SeriesTimestamp.At(AT) shouldBe SeriesTimestamp.At(AT)
            SeriesTimestamp.At(AT) shouldNotBe Any()
            SeriesTimestamp.At(AT).hashCode() shouldBe AT.hashCode()
            listOf(SeriesBound.Earliest, SeriesBound.Latest, SeriesBound.At(AT)).map(Any::toString) shouldBe
                listOf("Earliest", "Latest", "At($AT)")
            listOf(SeriesTimestamp.Now, SeriesTimestamp.At(AT)).map(Any::toString) shouldBe listOf("Now", "At($AT)")
            listOf(
                SeriesLabels.None,
                SeriesLabels.All,
                SeriesLabels.Selected(listOf(HIDDEN)),
            ).map(Any::toString) shouldBe
                listOf("None", "All", "Selected(1 names)")
            SeriesLabels.Selected(listOf(REGION)) shouldBe SeriesLabels.Selected(listOf(REGION))
            SeriesLabels.Selected(listOf(REGION)) shouldNotBe Any()
            SeriesLabels.Selected(listOf(REGION)).hashCode() shouldBe listOf(REGION).hashCode()
            SeriesAggregation.of("STD.P") shouldBe SeriesAggregation.PopulationDeviation
            SeriesAggregation.of("unknown") shouldBe null
        }
    }
})
