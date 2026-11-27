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

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.search.result.AggregatePage
import com.davils.kredis.search.result.SearchDocument
import com.davils.kredis.search.result.SearchInfo
import com.davils.kredis.search.result.SearchResult

internal object SearchDecoders {
    private const val TOTAL: String = "total_results"
    private const val RESULTS: String = "results"
    private const val ID: String = "id"
    private const val SCORE: String = "score"
    private const val ATTRIBUTES: String = "extra_attributes"
    private const val NAME: String = "index_name"
    private const val DOCUMENTS: String = "num_docs"
    private const val INDEXING: String = "indexing"
    private const val SEARCH: String = "a search result"
    private const val AGGREGATE: String = "an aggregate result"
    private const val INFO: String = "the info of an index"
    private const val PAIR: Int = 2

    val info: Decoder<SearchInfo> = Decoder(::infoOf)

    fun search(isWithScores: Boolean, isWithContent: Boolean): Decoder<SearchResult> =
        Decoder { reply -> searchOf(reply = reply, isWithScores = isWithScores, isWithContent = isWithContent) }

    fun aggregate(hasCursor: Boolean): Decoder<AggregatePage> = Decoder { reply -> pageOf(reply, hasCursor) }

    private fun searchOf(reply: Reply, isWithScores: Boolean, isWithContent: Boolean): DecodeResult<SearchResult> {
        val entries = reply as? Reply.Entries
        val result = entries?.let(::mappedResult)
            ?: flatResult(reply = reply, isWithScores = isWithScores, isWithContent = isWithContent)
        return Scalars.resultOf(result, SEARCH, reply)
    }

    private fun mappedResult(reply: Reply): SearchResult? {
        val fields = Scalars.fieldsOf(reply).orEmpty()
        val total = fields[TOTAL]?.let(Scalars::longOf)
        val results = fields[RESULTS]?.let(Decoders::itemsOf)
        val documents = results?.let { items -> Scalars.allOf(items.map(::mappedDocument)) }
        return resultOf(total, documents)
    }

    private fun mappedDocument(reply: Reply): SearchDocument? {
        val fields = Scalars.fieldsOf(reply).orEmpty()
        val id = fields[ID]?.let(Scalars::textOf)
        val attributes = attributesOf(fields)
        if (id == null || attributes == null) return null
        return SearchDocument(id, fields[SCORE]?.let(Scalars::doubleOf), attributes)
    }

    private fun attributesOf(fields: Map<String, Reply>): Map<String, String>? {
        val attributes = fields[ATTRIBUTES] ?: return emptyMap()
        return Scalars.textsOf(attributes)
    }

    private fun flatResult(reply: Reply, isWithScores: Boolean, isWithContent: Boolean): SearchResult? {
        val items = Decoders.itemsOf(reply) ?: return null
        val stride = 1 + Scalars.widthOf(isWithScores) + Scalars.widthOf(isWithContent)
        val rest = items.drop(1)
        val chunks = rest.chunked(stride).takeIf { rest.size % stride == 0 }
        val documents = chunks?.map { chunk ->
            flatDocument(chunk = chunk, isWithScores = isWithScores, isWithContent = isWithContent)
        }
        val total = items.firstOrNull()?.let(Scalars::longOf)
        return resultOf(total, documents?.let(Scalars::allOf))
    }

    private fun flatDocument(chunk: List<Reply>, isWithScores: Boolean, isWithContent: Boolean): SearchDocument? {
        val id = Scalars.textOf(chunk.first())
        val score = scoreOf(chunk, isWithScores)
        val fields = contentOf(chunk, isWithContent)
        val isScored = !isWithScores || score != null
        if (id == null || fields == null || !isScored) return null
        return SearchDocument(id, score, fields)
    }

    private fun scoreOf(chunk: List<Reply>, isWithScores: Boolean): Double? {
        if (!isWithScores) return null
        return Scalars.doubleOf(chunk[1])
    }

    private fun contentOf(chunk: List<Reply>, isWithContent: Boolean): Map<String, String>? {
        if (!isWithContent) return emptyMap()
        return Scalars.textsOf(chunk.last())
    }

    private fun resultOf(total: Long?, documents: List<SearchDocument>?): SearchResult? {
        if (total == null || documents == null) return null
        return SearchResult(total, documents)
    }

    private fun pageOf(reply: Reply, hasCursor: Boolean): DecodeResult<AggregatePage> {
        val page = cursorPageOf(reply).takeIf { hasCursor } ?: assembled(rowsOf(reply), 0).takeUnless { hasCursor }
        return Scalars.resultOf(page, AGGREGATE, reply)
    }

    private fun cursorPageOf(reply: Reply): AggregatePage? {
        val parts = Decoders.itemsOf(reply)?.takeIf { items -> items.size == PAIR } ?: return null
        return assembled(rowsOf(parts.first()), Scalars.longOf(parts.last()))
    }

    private fun assembled(rows: List<Map<String, String>>?, cursor: Long?): AggregatePage? {
        if (rows == null || cursor == null) return null
        return AggregatePage(rows, cursor)
    }

    private fun rowsOf(reply: Reply): List<Map<String, String>>? {
        val entries = reply as? Reply.Entries
        val rows = entries?.let(::mappedRowsOf) ?: flatRowsOf(reply)
        return rows?.let(Scalars::allOf)
    }

    private fun mappedRowsOf(reply: Reply): List<Map<String, String>?>? {
        val results = Scalars.fieldsOf(reply)?.get(RESULTS) ?: return null
        return Decoders.itemsOf(results)?.map(::mappedRow)
    }

    private fun flatRowsOf(reply: Reply): List<Map<String, String>?>? {
        val items = Decoders.itemsOf(reply) ?: return null
        return items.drop(1).map(Scalars::textsOf)
    }

    private fun mappedRow(reply: Reply): Map<String, String>? {
        val attributes = Scalars.fieldsOf(reply)?.get(ATTRIBUTES) ?: return null
        return Scalars.textsOf(attributes)
    }

    private fun infoOf(reply: Reply): DecodeResult<SearchInfo> {
        val fields = Scalars.fieldsOf(reply).orEmpty()
        val name = fields[NAME]?.let(Scalars::textOf)
        val documents = fields[DOCUMENTS]?.let(Scalars::longOf)
        val indexing = fields[INDEXING]?.let(Scalars::longOf)
        if (name == null || documents == null || indexing == null) return Decoders.rejected(INFO, reply)
        return Decoders.decoded(SearchInfo(name = name, documents = documents, isIndexing = indexing != 0L))
    }
}
