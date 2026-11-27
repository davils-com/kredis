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

package com.davils.kredis.commands.scan

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.counted
import com.davils.kredis.commands.internal.matching
import com.davils.kredis.commands.internal.then
import com.davils.kredis.commands.sortedset.Scored
import com.davils.kredis.commands.sortedset.ScoredDecoders
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

/**
 * The cursors of `SCAN`, `HSCAN`, `SSCAN` and `ZSCAN` as flows. A flow is cold: every collection walks the cursor
 * from the start, one command per page, and stops when the server returns to the start or the collector stops. A
 * failed page is emitted as the last element and ends the flow; nothing is retried beyond what the client retries
 * for a read. As Redis promises, an element that exists during the whole walk is emitted at least once, and an
 * element may be emitted more than once.
 *
 * @since 1.0.0
 */
public object Scans {
    private const val START: String = "0"

    private val types: Map<ScanType, String> = mapOf(
        ScanType.String to "string",
        ScanType.List to "list",
        ScanType.Set to "set",
        ScanType.SortedSet to "zset",
        ScanType.Hash to "hash",
        ScanType.Stream to "stream",
    )

    /**
     * `SCAN`: the keys of the database.
     *
     * @param commands runs the pages.
     * @param pattern the pattern the keys must match, or `null` for every key.
     * @param count how much work the server does per page, a hint and no limit, or `null` for its default.
     * @param type the type the values of the keys must have, or `null` for any.
     * @return the flow of the keys, or of the failure that ended the walk.
     * @since 1.0.0
     */
    public fun keys(
        commands: Commands,
        pattern: Pattern? = null,
        count: Long? = null,
        type: ScanType? = null,
    ): Flow<Outcome<Key, ClientFailure>> = paged(commands) { cursor ->
        command("SCAN", pageOf(ValueDecoders.keys), Safety.ReadOnly) {
            token(cursor)
            options(pattern, count)
            type?.let { present ->
                token("TYPE")
                token(types.getValue(present))
            }
        }
    }

    /**
     * `HSCAN`: the fields of the hash under [key] with their values.
     *
     * @param commands runs the pages.
     * @param key the key.
     * @param pattern the pattern the fields must match, or `null` for every field.
     * @param count how much work the server does per page, a hint and no limit, or `null` for its default.
     * @return the flow of the fields and their values, or of the failure that ended the walk.
     * @since 1.0.0
     */
    public fun hash(
        commands: Commands,
        key: Key,
        pattern: Pattern? = null,
        count: Long? = null,
    ): Flow<Outcome<Pair<Value, Value>, ClientFailure>> = paged(commands) { cursor ->
        command("HSCAN", pageOf(ValueDecoders.valuePairs), Safety.ReadOnly) {
            keyed(key, cursor)
            options(pattern, count)
        }
    }

    /**
     * `SSCAN`: the members of the set under [key].
     *
     * @param commands runs the pages.
     * @param key the key.
     * @param pattern the pattern the members must match, or `null` for every member.
     * @param count how much work the server does per page, a hint and no limit, or `null` for its default.
     * @return the flow of the members, or of the failure that ended the walk.
     * @since 1.0.0
     */
    public fun set(
        commands: Commands,
        key: Key,
        pattern: Pattern? = null,
        count: Long? = null,
    ): Flow<Outcome<Value, ClientFailure>> = paged(commands) { cursor ->
        command("SSCAN", pageOf(ValueDecoders.values), Safety.ReadOnly) {
            keyed(key, cursor)
            options(pattern, count)
        }
    }

    /**
     * `ZSCAN`: the members of the sorted set under [key] with their scores.
     *
     * @param commands runs the pages.
     * @param key the key.
     * @param pattern the pattern the members must match, or `null` for every member.
     * @param count how much work the server does per page, a hint and no limit, or `null` for its default.
     * @return the flow of the members and their scores, or of the failure that ended the walk.
     * @since 1.0.0
     */
    public fun sortedSet(
        commands: Commands,
        key: Key,
        pattern: Pattern? = null,
        count: Long? = null,
    ): Flow<Outcome<Scored, ClientFailure>> = paged(commands) { cursor ->
        command("ZSCAN", pageOf(ScoredDecoders.scored), Safety.ReadOnly) {
            keyed(key, cursor)
            options(pattern, count)
        }
    }

    private fun <T> paged(
        commands: Commands,
        command: (String) -> Command<ScanPage<T>>,
    ): Flow<Outcome<T, ClientFailure>> = flow {
        var cursor: String? = START
        while (cursor != null) {
            val page = commands.execute(command(cursor))
            cursor = emitted(this, page)
        }
    }

    private suspend fun <T> emitted(
        collector: FlowCollector<Outcome<T, ClientFailure>>,
        result: Outcome<ScanPage<T>, ClientFailure>,
    ): String? = when (result) {
        is Outcome.Success -> {
            val page = result.value
            page.items.forEach { item -> collector.emit(Outcome.Success(item)) }
            page.cursor.takeIf { cursor -> cursor != START }
        }

        is Outcome.Failure -> {
            collector.emit(result)
            null
        }
    }

    private fun <T> pageOf(items: Decoder<List<T>>): Decoder<ScanPage<T>> = Decoder { reply -> pageFrom(reply, items) }

    private fun <T> pageFrom(reply: Reply, items: Decoder<List<T>>): DecodeResult<ScanPage<T>> {
        val parts = ValueDecoders.partsOf(reply, 2) ?: return Decoders.rejected("a cursor and its items", reply)
        return Decoders.text.decode(parts[0]).then { cursor ->
            items.decode(parts[1]).then { found -> Decoders.decoded(ScanPage(cursor, found)) }
        }
    }

    private fun CommandBuilder.keyed(key: Key, cursor: String) {
        key(key)
        token(cursor)
    }

    private fun CommandBuilder.options(pattern: Pattern?, count: Long?) {
        pattern?.let { present -> matching(present) }
        count?.let { present -> counted(present) }
    }
}
