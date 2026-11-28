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

package com.davils.kredis.search.aggregate

import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.Limits
import com.davils.kredis.search.Search
import com.davils.kredis.search.SortField
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.fixture.INDEX
import com.davils.kredis.search.fixture.built
import com.davils.kredis.search.fixture.codes
import com.davils.kredis.search.fixture.wordsOf
import com.davils.kredis.search.query.Query
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val AGGREGATE: String = "FT.AGGREGATE"
private const val REDUCE: String = "REDUCE"
private const val COUNT: String = "COUNT"
private const val DIALECT: String = "DIALECT"
private const val WITHCURSOR: String = "WITHCURSOR"
private const val FIELD_A: String = "@a"
private const val FIELD_B: String = "@b"
private const val HALF: Double = 0.5
private const val TOO_HIGH: Double = 2.0
private const val CURSOR: Long = 7
private const val TWENTY: Long = 20
private const val FIVE: Int = 5
private const val HIDDEN: String = "never-shown"

private val ALL: Query = Query.All

class AggregationTest : FunSpec({
    context("an aggregation") {
        test("sends every step with the fields marked as properties") {
            val command = Search.aggregate(INDEX, ALL) {
                load("a")
                groupBy(
                    "a",
                    reducers = listOf(
                        count("n"), countDistinct("b"), sum("b"), average("b"), minimum("b"), maximum("b"),
                        quantile("b", HALF), standardDeviation("b"), distinctValues("b"), firstValue("b", alias = "f"),
                    ),
                )
                sortBy(SortField("a"), SortField("n", isAscending = false), max = FIVE)
                apply(expression = "@n * 2", alias = "double")
                filter("@n > 1")
                limit(offset = 0, count = TWENTY)
                cursor(CURSOR, 1.seconds)
                parameter("p", Value.of("v"))
            }

            wordsOf(command) shouldBe listOf(
                AGGREGATE, INDEX, "*", "LOAD", "1", FIELD_A, "GROUPBY", "1", FIELD_A,
                REDUCE, COUNT, "0", "AS", "n", REDUCE, "COUNT_DISTINCT", "1", FIELD_B, REDUCE, "SUM", "1", FIELD_B,
                REDUCE, "AVG", "1", FIELD_B, REDUCE, "MIN", "1", FIELD_B, REDUCE, "MAX", "1", FIELD_B,
                REDUCE, "QUANTILE", "2", FIELD_B, "0.5", REDUCE, "STDDEV", "1", FIELD_B, REDUCE, "TOLIST", "1", FIELD_B,
                REDUCE, "FIRST_VALUE", "1", FIELD_B, "AS", "f", "SORTBY", "4", FIELD_A, "ASC", "@n", "DESC", "MAX", "5",
                "APPLY", "@n * 2", "AS", "double", "FILTER", "@n > 1", "LIMIT", "0", "20",
                WITHCURSOR, COUNT, "7", "MAXIDLE", "1000", "PARAMS", "2", "p", "v", DIALECT, "2",
            )
        }

        test("sends a plain aggregation and a cursor without idle time") {
            wordsOf(Search.aggregate(INDEX, ALL)) shouldBe listOf(AGGREGATE, INDEX, "*", DIALECT, "2")
            wordsOf(Search.aggregate(INDEX, ALL) { sortBy(SortField("a")) }) shouldBe
                listOf(AGGREGATE, INDEX, "*", "SORTBY", "2", FIELD_A, "ASC", DIALECT, "2")
            firstValue("b") shouldBe Reducer(function = "FIRST_VALUE", field = "b", extra = emptyList(), alias = null)
            wordsOf(Search.aggregate(INDEX, ALL) { cursor(1) }) shouldBe
                listOf(AGGREGATE, INDEX, "*", WITHCURSOR, COUNT, "1", DIALECT, "2")
            wordsOf(Search.aggregate(INDEX, ALL) { groupBy(reducers = listOf(count())) }) shouldBe
                listOf(AGGREGATE, INDEX, "*", "GROUPBY", "0", REDUCE, COUNT, "0", DIALECT, "2")
        }

        test("may run on a replica and be retried only without a cursor") {
            Search.aggregate(INDEX, ALL).built().safety shouldBe Safety.ReadOnly
            Search.aggregate(INDEX, ALL) { sortBy(SortField("a")) }.built().safety shouldBe Safety.ReadOnly
            Search.aggregate(INDEX, ALL) { cursor(1) }.built().safety shouldBe Safety.Unsafe
            Search.aggregate(INDEX, ALL) { cursor(CURSOR, 1.seconds) }.built().safety shouldBe Safety.Unsafe
        }

        test("keeps an expression one argument") {
            val command = Search.aggregate(INDEX, ALL) { filter("@n > 1 LIMIT 0 0") }

            wordsOf(command) shouldBe listOf(AGGREGATE, INDEX, "*", "FILTER", "@n > 1 LIMIT 0 0", DIALECT, "2")
        }

        test("refuses impossible steps at once") {
            val outcome = Search.aggregate(INDEX, ALL) {
                load("a b")
                groupBy("@a", reducers = listOf(sum("b c"), count(alias = "x y"), quantile("b", TOO_HIGH)))
                sortBy(max = 0)
                apply(expression = "", alias = "x-y")
                filter(" ")
                limit(offset = -1, count = -1)
                dialect = 0
                cursor(0, Duration.ZERO)
            }

            outcome.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.TOO_MANY,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.TOO_LONG,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.TOO_LONG,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_DIALECT,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_DURATION,
            )
        }

        test("checks its steps and reducers at the limit and one past it") {
            val most = Search.aggregate(INDEX, ALL) {
                repeat(Limits.MAX_STEPS - 1) { limit(offset = 0, count = 1) }
                groupBy(reducers = List(Limits.MAX_STEPS) { count() })
            }
            val tooMany = Search.aggregate(INDEX, ALL) {
                repeat(Limits.MAX_STEPS) { limit(offset = 0, count = 1) }
                groupBy(reducers = List(Limits.MAX_STEPS + 1) { count() })
            }
            val tooManyReducers = Search.aggregate(
                INDEX,
                ALL,
            ) { groupBy(reducers = List(Limits.MAX_STEPS + 1) { count() }) }

            most.isSuccess shouldBe true
            tooMany.codes() shouldBe listOf(ViolationCodes.TOO_MANY)
            tooManyReducers.codes() shouldBe listOf(ViolationCodes.TOO_MANY)
        }

        test("is described and frozen once it is built") {
            val builder = AggregationBuilder(INDEX, ALL)
            val bare = builder.build()
            val paged = AggregationBuilder(INDEX, ALL)
            paged.cursor(1)

            bare.toString() shouldBe "Aggregation(0 steps, cursor=none)"
            paged.build().toString() shouldBe "Aggregation(0 steps, cursor=AggregateCursor(count=1, maxIdle=none))"
            shouldThrow<IllegalStateException> { builder.load("a") }
            shouldThrow<IllegalStateException> { builder.dialect = 1 }
        }
    }

    context("the parts of an aggregation") {
        test("are values that never show an expression") {
            val apply = AggregateStep.Apply(expression = HIDDEN, alias = "a")
            val cursor = AggregateCursor(1, 1.seconds)
            val reducer = sum("b")

            apply shouldBe AggregateStep.Apply(expression = HIDDEN, alias = "a")
            apply shouldNotBe AggregateStep.Filter(HIDDEN)
            apply shouldNotBe Any()
            apply.hashCode() shouldBe AggregateStep.Apply(expression = HIDDEN, alias = "a").hashCode()
            apply.toString() shouldNotContain HIDDEN
            cursor shouldBe AggregateCursor(1, 1.seconds)
            cursor shouldNotBe AggregateCursor(1)
            cursor shouldNotBe AggregateCursor(2, 1.seconds)
            cursor shouldNotBe Any()
            cursor.hashCode() shouldBe AggregateCursor(1, 1.seconds).hashCode()
            reducer shouldBe sum("b")
            reducer shouldNotBe average("b")
            reducer shouldNotBe Any()
            reducer.hashCode() shouldBe sum("b").hashCode()
            reducer.toString() shouldBe "Reducer(SUM)"
            reducer.function shouldBe "SUM"
            listOf(
                AggregateStep.Filter(HIDDEN),
                AggregateStep.Limit(offset = 0, count = 1),
                AggregateStep.SortBy(listOf(SortField("a"))),
                AggregateStep.GroupBy(listOf("a"), listOf(count())),
            ).forEach { step ->
                step shouldBe step
                step.hashCode() shouldNotBe 0
            }
            AggregateStep.Limit(offset = 0, count = 1) shouldBe AggregateStep.Limit(offset = 0, count = 1)
            AggregateStep.Filter(HIDDEN) shouldBe AggregateStep.Filter(HIDDEN)
            AggregateStep.SortBy(listOf(SortField("a"))) shouldBe AggregateStep.SortBy(listOf(SortField("a")))
            AggregateStep.GroupBy(listOf("a"), emptyList()) shouldBe AggregateStep.GroupBy(listOf("a"), emptyList())
            AggregateCursor(1).toString() shouldBe "AggregateCursor(count=1, maxIdle=none)"
            AggregateCursor(1, 1.seconds).toString() shouldBe "AggregateCursor(count=1, maxIdle=1s)"
        }
    }
})
