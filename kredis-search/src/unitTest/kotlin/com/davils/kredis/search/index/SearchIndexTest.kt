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

package com.davils.kredis.search.index

import com.davils.kredis.search.Limits
import com.davils.kredis.search.Search
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.fixture.codes
import com.davils.kredis.search.fixture.wordsOf
import com.davils.kredis.search.index.vector.VectorAlgorithm
import com.davils.kredis.search.index.vector.VectorMetric
import com.davils.kredis.search.index.vector.VectorType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

private const val BOOKS: String = "books"
private const val TITLE: String = "title"
private const val EMBEDDING: String = "embedding"
private const val GENRE: String = "genre"
private const val LABEL: String = "label"
private const val PLACE: String = "place"
private const val PLAIN: String = "plain"
private const val PAGES: String = "pages"
private const val LANGUAGE: String = "german"
private const val SORTABLE: String = "SORTABLE"
private const val NUMERIC: String = "NUMERIC"
private const val WEIGHT: Double = 2.0
private const val DIMENSIONS: Int = 4

class SearchIndexTest : FunSpec({
    context("an index") {
        test("is created with every kind of field") {
            val create = Search.create(BOOKS) {
                target = SearchTarget.Json
                prefix("book:")
                filter = "@year > 0"
                language = LANGUAGE
                field(
                    SearchField.Text(
                        path = "$.title",
                        alias = TITLE,
                        weight = WEIGHT,
                        isStemmed = false,
                        isSortable = true,
                    ),
                )
                field(SearchField.Text(PLAIN))
                field(SearchField.Numeric("year", isSortable = true))
                field(SearchField.Numeric(PAGES))
                field(SearchField.Tag(path = GENRE, separator = ';', isCaseSensitive = true, isSortable = true))
                field(SearchField.Tag(LABEL))
                field(SearchField.Geo(PLACE))
                field(
                    SearchField.Vector(
                        path = EMBEDDING,
                        dimensions = DIMENSIONS,
                        metric = VectorMetric.Euclidean,
                        algorithm = VectorAlgorithm.Hnsw,
                        type = VectorType.Float64,
                    ),
                )
            }

            wordsOf(create) shouldBe listOf(
                "FT.CREATE", BOOKS, "ON", "JSON", "PREFIX", "1", "book:", "FILTER", "@year > 0", "LANGUAGE", LANGUAGE,
                "SCHEMA", "$.title", "AS", TITLE, "TEXT", "WEIGHT", "2.0", "NOSTEM", SORTABLE, PLAIN, "TEXT",
                "year", NUMERIC, SORTABLE, PAGES, NUMERIC, GENRE, "TAG", "SEPARATOR", ";", "CASESENSITIVE",
                SORTABLE, LABEL, "TAG", PLACE, "GEO", EMBEDDING, "VECTOR", "HNSW", "6", "TYPE", "FLOAT64",
                "DIM", "4", "DISTANCE_METRIC", "L2",
            )
            VectorMetric.entries.map { metric -> metric.token } shouldBe listOf("COSINE", "L2", "IP")
            wordsOf(
                Search.create(BOOKS) { field(SearchField.Vector(path = EMBEDDING, dimensions = 1)) },
            ) shouldBe listOf(
                "FT.CREATE", BOOKS, "ON", "HASH", "SCHEMA", EMBEDDING, "VECTOR", "FLAT", "6", "TYPE", "FLOAT32",
                "DIM", "1",
                "DISTANCE_METRIC", "COSINE",
            )
        }

        test("reports every problem at once") {
            val outcome = Search.create(" ") {
                prefix(" ")
                language = "a b"
                filter = ""
            }

            outcome.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_NAME,
                ViolationCodes.INVALID_NAME,
                ViolationCodes.INVALID_NAME,
                ViolationCodes.TOO_LONG,
                ViolationCodes.MISSING_FIELDS,
            )
        }

        test("refuses fields it cannot express") {
            val outcome = Search.create(BOOKS) {
                field(SearchField.Geo(" "))
                field(SearchField.Vector(path = "v", dimensions = 0))
                field(SearchField.Vector(path = "w", dimensions = Limits.MAX_DIMENSIONS + 1))
                field(SearchField.Text(path = "t", alias = "a b"))
                field(SearchField.Text(path = "u", weight = 0.0))
                field(SearchField.Text(path = "x", weight = Double.NaN))
                field(SearchField.Tag(path = "y", separator = ' '))
                field(SearchField.Tag(path = "z", separator = '\uD83D'))
                field(SearchField.Tag(path = "q", separator = '\u0001'))
                field(SearchField.Text(path = "r", weight = Double.POSITIVE_INFINITY))
            }

            outcome.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_DIMENSIONS,
                ViolationCodes.INVALID_DIMENSIONS,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_SEPARATOR,
                ViolationCodes.INVALID_SEPARATOR,
                ViolationCodes.INVALID_SEPARATOR,
                ViolationCodes.INVALID_NUMBER,
            )
        }

        test("checks its lists at the limit and one past it") {
            val most = Search.create(BOOKS) {
                repeat(Limits.MAX_PREFIXES) { prefix("p") }
                repeat(Limits.MAX_FIELDS) { field(SearchField.Numeric("n")) }
            }
            val tooMany = Search.create(BOOKS) {
                repeat(Limits.MAX_PREFIXES + 1) { prefix("p") }
                repeat(Limits.MAX_FIELDS + 1) { field(SearchField.Numeric("n")) }
            }
            val longestPath = "p".repeat(Limits.MAX_PATH_LENGTH)
            val longestFilter = "f".repeat(Limits.MAX_EXPRESSION_LENGTH)

            most.isSuccess shouldBe true
            tooMany.codes() shouldBe listOf(ViolationCodes.TOO_MANY, ViolationCodes.TOO_MANY)
            Search.create(BOOKS) { field(SearchField.Numeric(longestPath)) }.isSuccess shouldBe true
            Search.create(BOOKS) { field(SearchField.Numeric(longestPath + "p")) }.codes() shouldBe
                listOf(ViolationCodes.INVALID_FIELD)
            val longest = Search.create(BOOKS) {
                filter = longestFilter
                field(SearchField.Numeric("n"))
            }
            val tooLong = Search.create(BOOKS) {
                filter = longestFilter + "f"
                field(SearchField.Numeric("n"))
            }

            longest.isSuccess shouldBe true
            tooLong.codes() shouldBe listOf(ViolationCodes.TOO_LONG)
        }

        test("is described and frozen once it is built") {
            val builder = SearchIndexBuilder(BOOKS)
            builder.field(SearchField.Geo(PLACE))
            val index = builder.build()

            index.toString() shouldContain BOOKS
            index.fields.single().name shouldBe PLACE
            shouldThrow<IllegalStateException> { builder.prefix("p") }
            shouldThrow<IllegalStateException> { builder.target = SearchTarget.Json }
        }
    }

    context("a field") {
        test("is a value named by its alias or its path") {
            val text = SearchField.Text(path = PLAIN, alias = TITLE)

            text.name shouldBe TITLE
            SearchField.Geo(PLACE).name shouldBe PLACE
            text shouldBe SearchField.Text(path = PLAIN, alias = TITLE)
            text shouldNotBe SearchField.Text(PLAIN)
            text shouldNotBe SearchField.Numeric(path = PLAIN, alias = TITLE)
            text shouldNotBe Any()
            text.hashCode() shouldBe SearchField.Text(path = PLAIN, alias = TITLE).hashCode()
            text.toString() shouldBe "Text(name=title)"
            SearchField.Geo(PLACE) shouldBe SearchField.Geo(PLACE)
            SearchField.Numeric(PAGES) shouldBe SearchField.Numeric(PAGES)
            SearchField.Tag(LABEL) shouldBe SearchField.Tag(LABEL)
            SearchField.Vector(
                path = EMBEDDING,
                dimensions = 1,
            ) shouldBe SearchField.Vector(path = EMBEDDING, dimensions = 1)
            SearchField.Tag(LABEL) shouldNotBe SearchField.Tag(LABEL, isSortable = true)
        }
    }
})
