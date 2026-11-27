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
import com.davils.kredis.search.result.SpellSuggestion
import com.davils.kredis.search.result.Suggestion

internal object HelperDecoders {
    private const val RESULTS: String = "results"
    private const val TERM: String = "TERM"
    private const val TERM_PARTS: Int = 3
    private const val PAIR: Int = 2
    private const val SPELLING: String = "spelling suggestions"
    private const val SUGGESTIONS: String = "suggestions"
    private const val SYNONYMS: String = "synonym groups"

    val texts: Decoder<List<String>> = Decoders.list(Decoders.text)

    val spelling: Decoder<Map<String, List<SpellSuggestion>>> = Decoder(::spellingOf)

    val synonyms: Decoder<Map<String, List<String>>> = Decoder(::synonymsOf)

    fun suggestions(isWithScores: Boolean): Decoder<List<Suggestion>> =
        Decoder { reply -> suggestionsOf(reply, isWithScores) }

    private fun spellingOf(reply: Reply): DecodeResult<Map<String, List<SpellSuggestion>>> {
        val entries = reply as? Reply.Entries
        val spelling = entries?.let(::mappedSpelling) ?: flatSpelling(reply)
        return Scalars.resultOf(spelling, SPELLING, reply)
    }

    private fun mappedSpelling(reply: Reply): Map<String, List<SpellSuggestion>>? {
        val results = Scalars.fieldsOf(reply)?.get(RESULTS)
        val terms = results?.let(Scalars::fieldsOf) ?: return null
        val read = terms.mapNotNull { (term, suggestions) -> Scalars.both(term, mappedSuggestions(suggestions)) }
        return read.toMap().takeIf { read.size == terms.size }
    }

    private fun mappedSuggestions(reply: Reply): List<SpellSuggestion>? {
        val items = Decoders.itemsOf(reply) ?: return null
        return Scalars.allOf(items.map(::mappedSuggestion))
    }

    private fun mappedSuggestion(reply: Reply): SpellSuggestion? {
        val fields = Scalars.fieldsOf(reply).orEmpty()
        val pair = fields.entries.singleOrNull()
        val score = pair?.let { entry -> Scalars.doubleOf(entry.value) }
        return spellOf(pair?.key, score)
    }

    private fun flatSpelling(reply: Reply): Map<String, List<SpellSuggestion>>? {
        val items = Decoders.itemsOf(reply) ?: return null
        val terms = items.mapNotNull(::flatTerm)
        return terms.toMap().takeIf { terms.size == items.size }
    }

    private fun flatTerm(reply: Reply): Pair<String, List<SpellSuggestion>>? {
        val parts = Decoders.itemsOf(reply).orEmpty()
        if (parts.size != TERM_PARTS || Scalars.textOf(parts[0]) != TERM) return null
        return Scalars.both(Scalars.textOf(parts[1]), flatSuggestions(parts[2]))
    }

    private fun flatSuggestions(reply: Reply): List<SpellSuggestion>? {
        val items = Decoders.itemsOf(reply) ?: return null
        return Scalars.allOf(items.map(::flatSuggestion))
    }

    private fun flatSuggestion(reply: Reply): SpellSuggestion? {
        val parts = Decoders.itemsOf(reply)?.takeIf { found -> found.size == PAIR }
        val suggestion = parts?.let { found -> Scalars.textOf(found[1]) }
        val score = parts?.let { found -> Scalars.doubleOf(found[0]) }
        return spellOf(suggestion, score)
    }

    private fun spellOf(suggestion: String?, score: Double?): SpellSuggestion? {
        if (suggestion == null || score == null) return null
        return SpellSuggestion(suggestion, score)
    }

    private fun suggestionsOf(reply: Reply, isWithScores: Boolean): DecodeResult<List<Suggestion>> {
        if (reply == Reply.Nil) return Decoders.decoded(emptyList())
        val width = 1 + Scalars.widthOf(isWithScores)
        val items = Decoders.itemsOf(reply)
        val chunks = items?.takeIf { found -> found.size % width == 0 }?.chunked(width)
        val read = chunks?.map { chunk -> suggestionOf(chunk, isWithScores) }
        return Scalars.resultOf(read?.let(Scalars::allOf), SUGGESTIONS, reply)
    }

    private fun suggestionOf(chunk: List<Reply>, isWithScores: Boolean): Suggestion? {
        val text = Scalars.textOf(chunk.first())
        val score = Scalars.doubleOf(chunk.last()).takeIf { isWithScores }
        val isScored = !isWithScores || score != null
        if (text == null || !isScored) return null
        return Suggestion(text, score)
    }

    private fun synonymsOf(reply: Reply): DecodeResult<Map<String, List<String>>> {
        val entries = Decoders.entriesOf(reply)
        val read = entries?.map { entry -> Scalars.both(Scalars.textOf(entry.key), textsOf(entry.value)) }
        val synonyms = read?.let(Scalars::allOf)?.toMap()
        return Scalars.resultOf(synonyms, SYNONYMS, reply)
    }

    private fun textsOf(reply: Reply): List<String>? {
        val decoded = texts.decode(reply) as? DecodeResult.Decoded
        return decoded?.value
    }
}
