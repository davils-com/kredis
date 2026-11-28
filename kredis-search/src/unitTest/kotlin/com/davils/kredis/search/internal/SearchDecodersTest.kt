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

package com.davils.kredis.search.internal

import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.search.fixture.bulk
import com.davils.kredis.search.fixture.decimal
import com.davils.kredis.search.fixture.decoded
import com.davils.kredis.search.fixture.list
import com.davils.kredis.search.fixture.map
import com.davils.kredis.search.fixture.number
import com.davils.kredis.search.fixture.rejectsAll
import com.davils.kredis.search.result.AggregatePage
import com.davils.kredis.search.result.SearchDocument
import com.davils.kredis.search.result.SearchInfo
import com.davils.kredis.search.result.SearchResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain

private const val SCORE: Double = 0.5
private const val CURSOR: Long = 9
private const val TOTAL: String = "total_results"
private const val RESULTS: String = "results"
private const val ATTRIBUTES: String = "extra_attributes"
private const val SCORE_FIELD: String = "score"
private const val ID: String = "id"
private const val NAME: String = "index_name"
private const val DOCUMENTS: String = "num_docs"
private const val INDEXING: String = "indexing"
private const val HIDDEN: String = "never-shown"

private val FIELDS: Map<String, String> = mapOf("a" to "1")
private val FULL: Decoder<SearchResult> = SearchDecoders.search(isWithScores = true, isWithContent = true)
private val BARE: Decoder<SearchResult> = SearchDecoders.search(isWithScores = false, isWithContent = false)
private val PLAIN: Decoder<AggregatePage> = SearchDecoders.aggregate(hasCursor = false)
private val PAGED: Decoder<AggregatePage> = SearchDecoders.aggregate(hasCursor = true)

private fun document(score: Double? = null, fields: Map<String, String> = FIELDS): SearchDocument =
    SearchDocument("d", score, fields)

private fun results(vararg documents: Reply): Reply = map(TOTAL to number(1), RESULTS to list(*documents))

class SearchDecodersTest : FunSpec({
    context("a search result") {
        test("is read from a RESP3 map") {
            val reply = results(
                map(ID to bulk("d"), SCORE_FIELD to decimal(SCORE), ATTRIBUTES to map("a" to number(1))),
            )

            FULL.decode(reply) shouldBe decoded(SearchResult(1, listOf(document(SCORE))))
        }

        test("is read from a RESP3 map without content") {
            BARE.decode(results(map(ID to bulk("d")))) shouldBe
                decoded(SearchResult(1, listOf(document(fields = emptyMap()))))
        }

        test("is read from a RESP2 list") {
            FULL.decode(list(number(1), bulk("d"), bulk("0.5"), list(bulk("a"), bulk("1")))) shouldBe
                decoded(SearchResult(1, listOf(document(SCORE))))
            BARE.decode(list(number(1), bulk("d"))) shouldBe
                decoded(SearchResult(1, listOf(document(fields = emptyMap()))))
        }

        test("is rejected when it is malformed") {
            FULL.rejectsAll(
                Reply.Status("OK"),
                list(),
                list(number(1), bulk("d")),
                list(number(1), bulk("d"), bulk(SCORE_FIELD), list(bulk("a"), bulk("1"))),
                list(number(1), list(), bulk("0.5"), list(bulk("a"), bulk("1"))),
                list(number(1), bulk("d"), bulk("0.5"), list(bulk("a"))),
                list(bulk("many"), bulk("d"), bulk("0.5"), list(bulk("a"), bulk("1"))),
                map(TOTAL to number(1)),
                results(number(1)),
                Reply.Entries(listOf(ReplyEntry(key = number(1), value = number(1)))),
                results(map(SCORE_FIELD to decimal(SCORE))),
                results(map(ID to bulk("d"), ATTRIBUTES to number(1))),
                results(map(ID to bulk("d"), ATTRIBUTES to map("a" to list()))),
            )
        }

        test("is a value that never shows a document") {
            val result = SearchResult(1, listOf(SearchDocument(HIDDEN, null, mapOf(HIDDEN to HIDDEN))))

            result.toString() shouldNotContain HIDDEN
            result.documents.single().toString() shouldNotContain HIDDEN
            result shouldNotBe SearchResult(2, result.documents)
            result shouldNotBe SearchResult(1, emptyList())
            result shouldNotBe Any()
            result.hashCode() shouldBe SearchResult(1, result.documents).hashCode()
            document() shouldNotBe document(SCORE)
            document() shouldNotBe Any()
            document().hashCode() shouldBe document().hashCode()
        }
    }

    context("an aggregate page") {
        test("is read from RESP3 maps and RESP2 lists") {
            val mapped = map(RESULTS to list(map(ATTRIBUTES to map("a" to bulk("1")))))
            val flat = list(number(1), list(bulk("a"), bulk("1")))

            PLAIN.decode(mapped) shouldBe decoded(AggregatePage(listOf(FIELDS), 0))
            PLAIN.decode(flat) shouldBe decoded(AggregatePage(listOf(FIELDS), 0))
            PLAIN.decode(list(number(1), list(bulk("a"), number(1)))) shouldBe decoded(AggregatePage(listOf(FIELDS), 0))
            PLAIN.decode(list(number(1), list(bulk("a"), decimal(1.0)))) shouldBe
                decoded(AggregatePage(listOf(mapOf("a" to "1.0")), 0))
            PAGED.decode(list(flat, number(CURSOR))) shouldBe decoded(AggregatePage(listOf(FIELDS), CURSOR))
        }

        test("is rejected when it is malformed") {
            PAGED.rejectsAll(
                list(number(1), list(bulk("a"), bulk("1"))),
                list(list(number(1)), bulk("x")),
                number(1),
                list(number(1)),
            )
            PLAIN.rejectsAll(
                Reply.Status("OK"),
                list(number(1), list(bulk("a"))),
                map(RESULTS to list(map("values" to list()))),
                map(RESULTS to number(1)),
                map("other" to list()),
                map(RESULTS to list(number(1))),
                Reply.Entries(listOf(ReplyEntry(key = number(1), value = list()))),
            )
        }

        test("is a value that never shows a row") {
            val page = AggregatePage(listOf(mapOf(HIDDEN to HIDDEN)), CURSOR)

            page.toString() shouldNotContain HIDDEN
            page.isLast shouldBe false
            AggregatePage(emptyList(), 0).isLast shouldBe true
            page shouldNotBe AggregatePage(page.rows, 0)
            page shouldNotBe AggregatePage(emptyList(), CURSOR)
            page shouldNotBe Any()
            page.hashCode() shouldBe AggregatePage(page.rows, CURSOR).hashCode()
        }
    }

    context("the info of an index") {
        test("is read from texts and numbers") {
            val texts = list(bulk(NAME), bulk("i"), bulk(DOCUMENTS), bulk("2"), bulk(INDEXING), bulk("0"))
            val numbers = map(NAME to bulk("i"), DOCUMENTS to decimal(2.0), INDEXING to number(1))
            val idle = SearchInfo("i", 2, isIndexing = false)

            SearchDecoders.info.decode(texts) shouldBe decoded(idle)
            SearchDecoders.info.decode(numbers) shouldBe decoded(SearchInfo("i", 2, isIndexing = true))
            idle shouldNotBe Any()
            idle.hashCode() shouldBe SearchInfo("i", 2, isIndexing = false).hashCode()
            idle.toString() shouldBe "SearchInfo(name=i, documents=2, isIndexing=false)"
            val forged = SearchInfo("i\nforged\u001b[2J", 1, isIndexing = false).toString()
            forged shouldNotContain "\n"
            forged shouldNotContain "\u001b"
        }

        test("is rejected when a field is missing") {
            SearchDecoders.info.rejectsAll(
                map(DOCUMENTS to number(1), INDEXING to number(0)),
                map(NAME to bulk("i"), INDEXING to number(0)),
                map(NAME to bulk("i"), DOCUMENTS to bulk("many"), INDEXING to number(0)),
                map(NAME to bulk("i"), DOCUMENTS to bulk("inf"), INDEXING to number(0)),
                map(NAME to bulk("i"), DOCUMENTS to number(1)),
                map(NAME to list(), DOCUMENTS to number(1), INDEXING to number(0)),
            )
        }
    }
})
