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

package com.davils.kredis.search

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.search.aggregate.AggregationBuilder
import com.davils.kredis.search.internal.OpenCursor
import com.davils.kredis.search.query.Query
import com.davils.kredis.search.result.AggregatePage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.withContext

/**
 * Reads every page of an aggregation, following its cursor until the server reports the last page. The flow is cold:
 * every collection runs the aggregation anew. When the collection ends early, fails or is cancelled while a cursor is
 * open, the cursor is deleted through `FT.CURSOR DEL`, without cancellation, so the server never keeps it until it
 * idles out. A failure is emitted as the last page; invalid input is emitted as a `ClientFailure.Invalid` and nothing
 * is sent.
 *
 * @receiver the commands the pages are read through.
 * @param index the name of the index.
 * @param query the query; it is escaped and checked.
 * @param configure describes the pipeline; without a cursor, the aggregation is read as one page.
 * @return the pages, in order.
 * @since 1.0.0
 */
public fun Commands.aggregatePages(
    index: String,
    query: Query,
    configure: AggregationBuilder.() -> Unit,
): Flow<Outcome<AggregatePage, ClientFailure>> = flow {
    val open = OpenCursor()
    val first = Search.aggregate(index, query, configure)
    val pages = flow { read(commands = this@aggregatePages, open = open, index = index, first = first) }
    emitAll(pages.onCompletion { released(commands = this@aggregatePages, open = open, index = index) })
}

private suspend fun FlowCollector<Outcome<AggregatePage, ClientFailure>>.read(
    commands: Commands,
    open: OpenCursor,
    index: String,
    first: Outcome<Command<AggregatePage>, ClientFailure>,
) {
    val result = first.flatMap { command -> commands.execute(command) }
    open.cursor = result.getOrNull()?.cursor ?: 0L
    emit(result)
    var isReading = open.cursor != 0L
    while (isReading) {
        val page = commands.execute(Search.cursorRead(index, open.cursor))
        val next = page.getOrNull()?.cursor
        open.cursor = next ?: open.cursor
        isReading = next != null && next != 0L
        emit(page)
    }
}

private suspend fun released(commands: Commands, open: OpenCursor, index: String) {
    val cursor = open.cursor
    if (cursor == 0L) return
    open.cursor = 0L
    withContext(NonCancellable) { commands.execute(Search.cursorDelete(index, cursor)) }
}
