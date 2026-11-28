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

package com.davils.kredis.search

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.command.commandOf
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.search.aggregate.AggregationBuilder
import com.davils.kredis.search.index.SearchField
import com.davils.kredis.search.index.SearchIndexBuilder
import com.davils.kredis.search.internal.FieldArguments
import com.davils.kredis.search.internal.HelperDecoders
import com.davils.kredis.search.internal.Lookup
import com.davils.kredis.search.internal.Naming
import com.davils.kredis.search.internal.QueryText
import com.davils.kredis.search.internal.SearchArguments.aggregating
import com.davils.kredis.search.internal.SearchArguments.schema
import com.davils.kredis.search.internal.SearchArguments.searching
import com.davils.kredis.search.internal.SearchDecoders
import com.davils.kredis.search.internal.Target
import com.davils.kredis.search.query.Query
import com.davils.kredis.search.query.SearchOptionsBuilder
import com.davils.kredis.search.result.AggregatePage
import com.davils.kredis.search.result.SearchInfo
import com.davils.kredis.search.result.SearchResult
import com.davils.kredis.search.result.SpellSuggestion

/**
 * The commands of the indexes, queries, aggregations, cursors and aliases of the search of Redis. Every name, field
 * and value travels as one argument; every query is escaped and checked, so that no input can add an operator, a
 * field or an option. A command whose input is invalid is never built: its outcome is a `ClientFailure.Invalid` that
 * reports every problem at once, under the codes of [ViolationCodes].
 *
 * @since 1.0.0
 */
public object Search {
    private const val SUBJECT: String = "search"
    private const val CURSOR: String = "FT.CURSOR"

    /**
     * Creates an index through `FT.CREATE`.
     *
     * @param name the name of the index.
     * @param configure describes the index and its schema.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun create(name: String, configure: SearchIndexBuilder.() -> Unit): Outcome<Command<Unit>, ClientFailure> {
        val builder = SearchIndexBuilder(name)
        builder.configure()
        return builder.commandOf { index -> command("FT.CREATE", Decoders.ok) { schema(index) } }
    }

    /**
     * Adds a field to the schema of an index through `FT.ALTER`.
     *
     * @param index the name of the index.
     * @param field the field.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun alter(index: String, field: SearchField): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Target(index, field = field)) { target ->
            command("FT.ALTER", Decoders.ok) {
                token(target.index)
                token("SCHEMA")
                token("ADD")
                FieldArguments.of(field).forEach(::token)
            }
        }

    /**
     * Drops an index through `FT.DROPINDEX`.
     *
     * @param index the name of the index.
     * @param isDeletingDocuments whether the indexed documents are deleted too.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun drop(index: String, isDeletingDocuments: Boolean = false): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Target(index)) { target ->
            command("FT.DROPINDEX", Decoders.ok) {
                token(target.index)
                if (isDeletingDocuments) token("DD")
            }
        }

    /**
     * Lists the names of every index through `FT._LIST`.
     *
     * @return the command.
     * @since 1.0.0
     */
    public fun indexes(): Command<List<String>> = command("FT._LIST", HelperDecoders.texts, Safety.ReadOnly)

    /**
     * Describes an index through `FT.INFO`.
     *
     * @param index the name of the index.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun info(index: String): Outcome<Command<SearchInfo>, ClientFailure> =
        checked(SUBJECT, Target(index)) { target ->
            command("FT.INFO", SearchDecoders.info, Safety.ReadOnly) { token(target.index) }
        }

    /**
     * Searches an index through `FT.SEARCH`.
     *
     * @param index the name of the index.
     * @param query the query; it is escaped and checked.
     * @param configure describes the options of the search.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun query(
        index: String,
        query: Query,
        configure: SearchOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<SearchResult>, ClientFailure> {
        val builder = SearchOptionsBuilder(index, query)
        builder.configure()
        return builder.commandOf { options ->
            val decoder = SearchDecoders.search(
                isWithScores = options.isWithScores,
                isWithContent = options.isWithContent,
            )
            command("FT.SEARCH", decoder, Safety.ReadOnly) { searching(options) }
        }
    }

    /**
     * Aggregates the documents of an index through `FT.AGGREGATE`. With a cursor, only the first page is read; read
     * the rest through [readCursor], or read every page through `aggregatePages`, which also deletes the cursor.
     *
     * Without a cursor the command is read-only and may run on a replica. With a cursor it is unsafe: the cursor lives
     * on the server that opened it, where `FT.CURSOR READ` and `FT.CURSOR DEL` must find it, so it runs on the primary
     * and is never retried after it may have opened one.
     *
     * @param index the name of the index.
     * @param query the query; it is escaped and checked.
     * @param configure describes the pipeline.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun aggregate(
        index: String,
        query: Query,
        configure: AggregationBuilder.() -> Unit = {},
    ): Outcome<Command<AggregatePage>, ClientFailure> {
        val builder = AggregationBuilder(index, query)
        builder.configure()
        return builder.commandOf { aggregation ->
            command(
                name = "FT.AGGREGATE",
                decoder = SearchDecoders.aggregate(hasCursor = aggregation.cursor != null),
                safety = Safety.ReadOnly.takeIf { aggregation.cursor == null } ?: Safety.Unsafe,
            ) { aggregating(aggregation) }
        }
    }

    /**
     * Reads the next page of an aggregation through `FT.CURSOR READ`; running it twice reads two pages.
     *
     * @param index the name of the index.
     * @param cursor the cursor of the page before.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun readCursor(index: String, cursor: Long): Outcome<Command<AggregatePage>, ClientFailure> =
        checked(SUBJECT, Target(index)) { target -> cursorRead(target.index, cursor) }

    /**
     * Deletes a cursor through `FT.CURSOR DEL`.
     *
     * @param index the name of the index.
     * @param cursor the cursor.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun deleteCursor(index: String, cursor: Long): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Target(index)) { target -> cursorDelete(target.index, cursor) }

    /**
     * Lists the distinct values of a tag field through `FT.TAGVALS`.
     *
     * @param index the name of the index.
     * @param field the name of the tag field, letters, digits and underscores.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun tagValues(index: String, field: String): Outcome<Command<List<String>>, ClientFailure> =
        checked(SUBJECT, Target(index, tag = field)) { target ->
            command("FT.TAGVALS", HelperDecoders.texts, Safety.ReadOnly) {
                token(target.index)
                token(field)
            }
        }

    /**
     * Explains how the server reads a query through `FT.EXPLAIN`.
     *
     * @param index the name of the index.
     * @param query the query; it is escaped and checked.
     * @param dialect the dialect, from 1 to 4.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun explain(
        index: String,
        query: Query,
        dialect: Int = SearchOptionsBuilder.DEFAULT_DIALECT,
    ): Outcome<Command<String>, ClientFailure> = checked(SUBJECT, Lookup(index, query, dialect = dialect)) { lookup ->
        command("FT.EXPLAIN", Decoders.text, Safety.ReadOnly) {
            token(lookup.index)
            token(QueryText.render(lookup.query))
            token("DIALECT")
            number(dialect.toLong())
        }
    }

    /**
     * Suggests corrections of the misspelled terms of a query through `FT.SPELLCHECK`.
     *
     * The server looks for its options `DISTANCE`, `TERMS` and `FULLSCOREINFO` among all arguments, the index and the
     * query included, so an index or a query that reads as one of them in any case is refused with
     * [ViolationCodes.RESERVED_WORD] instead of being misread.
     *
     * @param index the name of the index.
     * @param query the query; it is escaped and checked, and refused when it reads as an option of the command.
     * @param distance the most edits of a correction, from 1 to [Limits.MAX_SPELL_DISTANCE].
     * @return the command, whose value maps every misspelled term to its corrections, or why the input is invalid.
     * @since 1.0.0
     */
    public fun spellcheck(
        index: String,
        query: Query,
        distance: Int = 1,
    ): Outcome<Command<Map<String, List<SpellSuggestion>>>, ClientFailure> =
        checked(SUBJECT, Lookup(index, query, distance = distance)) { lookup ->
            command("FT.SPELLCHECK", HelperDecoders.spelling, Safety.ReadOnly) {
                token(lookup.index)
                token(QueryText.render(lookup.query))
                token("DISTANCE")
                number(distance.toLong())
            }
        }

    /**
     * Adds an alias of an index through `FT.ALIASADD`.
     *
     * @param alias the alias.
     * @param index the name of the index.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun addAlias(alias: String, index: String): Outcome<Command<Unit>, ClientFailure> =
        aliased(name = "FT.ALIASADD", alias = alias, index = index, safety = Safety.Unsafe)

    /**
     * Points an alias at an index through `FT.ALIASUPDATE`, adding it when it is missing.
     *
     * @param alias the alias.
     * @param index the name of the index.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun updateAlias(alias: String, index: String): Outcome<Command<Unit>, ClientFailure> =
        aliased(name = "FT.ALIASUPDATE", alias = alias, index = index, safety = Safety.Idempotent)

    /**
     * Removes an alias through `FT.ALIASDEL`.
     *
     * @param alias the alias.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun deleteAlias(alias: String): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Naming(alias)) { naming -> command("FT.ALIASDEL", Decoders.ok) { token(naming.name) } }

    internal fun cursorRead(index: String, cursor: Long): Command<AggregatePage> = command(
        name = CURSOR,
        decoder = SearchDecoders.aggregate(hasCursor = true),
        safety = Safety.Unsafe,
        subcommand = "READ",
    ) {
        token(index)
        number(cursor)
    }

    internal fun cursorDelete(index: String, cursor: Long): Command<Unit> = command(
        name = CURSOR,
        decoder = Decoders.ok,
        safety = Safety.Idempotent,
        subcommand = "DEL",
    ) {
        token(index)
        number(cursor)
    }

    private fun aliased(
        name: String,
        alias: String,
        index: String,
        safety: Safety,
    ): Outcome<Command<Unit>, ClientFailure> = checked(SUBJECT, Naming(alias, other = index)) { naming ->
        command(name, Decoders.ok, safety) {
            token(naming.name)
            token(index)
        }
    }
}
