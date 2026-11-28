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

package com.davils.kredis.commands.list

import com.davils.kredis.commands.internal.Timeouts
import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.seconds
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration

/**
 * The commands of lists: `LPUSH`, `RPOP`, `LRANGE`, `LMOVE`, the blocking `BLPOP`, `BRPOP` and `BLMOVE` and the like.
 * Every function only builds a command; run a plain one through any `Commands` and a blocking one through
 * `BlockingCommands`, which only an exclusive scope offers.
 *
 * A blocking command waits at most its timeout: [Duration.INFINITE] and zero wait without limit, as Redis reads zero,
 * a positive timeout below one millisecond waits one millisecond and a negative timeout is refused by the server.
 *
 * @since 1.0.0
 */
public object Lists {
    private const val BEFORE: String = "BEFORE"
    private const val AFTER: String = "AFTER"
    private const val LAST: Long = -1

    /**
     * `LPUSH` or `RPUSH`: adds [values] at [end], one after the other.
     *
     * @param key the key.
     * @param values the values; Redis refuses an empty list.
     * @param end the end the values are added at.
     * @return the command, which decodes the new length.
     * @since 1.0.0
     */
    public fun push(key: Key, values: List<Value>, end: ListEnd): Command<Long> =
        command(pushOf(end), Decoders.integer) {
            key(key)
            values(values)
        }

    /**
     * `LPOP` or `RPOP`: removes and answers values at [end].
     *
     * @param key the key.
     * @param end the end the values are taken from.
     * @param count how many values, zero or more.
     * @return the command, which decodes the values, empty for a missing key.
     * @since 1.0.0
     */
    public fun pop(key: Key, end: ListEnd, count: Long = 1): Command<List<Value>> =
        command(popOf(end), ValueDecoders.valuesOrNil) {
            key(key)
            number(count)
        }

    /**
     * `LRANGE`: the values from [start] to [stop], both included.
     *
     * @param key the key.
     * @param start the first index; negative indices count from the tail.
     * @param stop the last index; negative indices count from the tail.
     * @return the command, which decodes the values.
     * @since 1.0.0
     */
    public fun range(key: Key, start: Long, stop: Long): Command<List<Value>> =
        command("LRANGE", ValueDecoders.values, Safety.ReadOnly) {
            key(key)
            number(start)
            number(stop)
        }

    /**
     * `LINDEX`: the value at [index].
     *
     * @param key the key.
     * @param index the index; negative indices count from the tail.
     * @return the command, which decodes the value or `null` outside the list.
     * @since 1.0.0
     */
    public fun index(key: Key, index: Long): Command<Value?> =
        command("LINDEX", ValueDecoders.nullableValue, Safety.ReadOnly) {
            key(key)
            number(index)
        }

    /**
     * `LSET`: replaces the value at [index].
     *
     * @param key the key.
     * @param index the index; Redis refuses an index outside the list.
     * @param value the value.
     * @return the command.
     * @since 1.0.0
     */
    public fun set(key: Key, index: Long, value: Value): Command<Unit> =
        command("LSET", Decoders.ok, Safety.Idempotent) {
            key(key)
            number(index)
            value(value)
        }

    /**
     * `LINSERT`: inserts [value] next to the first occurrence of [pivot].
     *
     * @param key the key.
     * @param pivot the value to insert next to.
     * @param value the value.
     * @param isBefore whether [value] goes before [pivot] rather than after it.
     * @return the command, which decodes the new length, `-1` when [pivot] was not found and `0` for a missing key.
     * @since 1.0.0
     */
    public fun insert(key: Key, pivot: Value, value: Value, isBefore: Boolean = true): Command<Long> =
        command("LINSERT", Decoders.integer) {
            key(key)
            token(BEFORE.takeIf { isBefore } ?: AFTER)
            value(pivot)
            value(value)
        }

    /**
     * `LLEN`: the length of the list.
     *
     * @param key the key.
     * @return the command, which decodes the length.
     * @since 1.0.0
     */
    public fun length(key: Key): Command<Long> = command("LLEN", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * `LREM`: removes occurrences of [value].
     *
     * @param key the key.
     * @param value the value.
     * @param count how many: positive from the head, negative from the tail and zero for all.
     * @return the command, which decodes how many were removed.
     * @since 1.0.0
     */
    public fun remove(key: Key, value: Value, count: Long = 0): Command<Long> = command("LREM", Decoders.integer) {
        key(key)
        number(count)
        value(value)
    }

    /**
     * `LTRIM`: keeps only the values from [start] to [stop], both included.
     *
     * The command is idempotent, and so retried after a lost reply, only when trimming again cannot remove more: from
     * the head, with [start] `0` and [stop] `-1` or not negative, or to the tail, with a negative [start] and [stop]
     * `-1`. Every other range is unsafe, because a repeated `LTRIM q 100 -1` drops a hundred more values.
     *
     * @param key the key.
     * @param start the first index; negative indices count from the tail.
     * @param stop the last index; negative indices count from the tail.
     * @return the command.
     * @since 1.0.0
     */
    public fun trim(key: Key, start: Long, stop: Long): Command<Unit> =
        command("LTRIM", Decoders.ok, trimSafetyOf(start = start, stop = stop)) {
            key(key)
            number(start)
            number(stop)
        }

    private fun trimSafetyOf(start: Long, stop: Long): Safety {
        val isFromHead = start == 0L && (stop == LAST || stop >= 0L)
        val isToTail = start < 0L && stop == LAST
        return Safety.Idempotent.takeIf { isFromHead || isToTail } ?: Safety.Unsafe
    }

    /**
     * `LMOVE`: moves a value from [from] of [source] to [to] of [target].
     *
     * @param source the key of the list the value leaves.
     * @param target the key of the list the value joins.
     * @param from the end the value is taken from.
     * @param to the end the value is added at.
     * @return the command, which decodes the value or `null` for an empty source.
     * @since 1.0.0
     */
    public fun move(source: Key, target: Key, from: ListEnd, to: ListEnd): Command<Value?> =
        command("LMOVE", ValueDecoders.nullableValue) { moved(source = source, target = target, from = from, to = to) }

    /**
     * `LPOS`: the index of the first occurrence of [value].
     *
     * @param key the key.
     * @param value the value.
     * @return the command, which decodes the index or `null` when the value was not found.
     * @since 1.0.0
     */
    public fun position(key: Key, value: Value): Command<Long?> =
        command("LPOS", ValueDecoders.nullableInteger, Safety.ReadOnly) {
            key(key)
            value(value)
        }

    /**
     * `BLPOP` or `BRPOP`: waits until one of [keys] has a value at [end], then removes and answers it.
     *
     * @param keys the keys, in the order they are tried; Redis refuses an empty list.
     * @param end the end the value is taken from.
     * @param timeout how long the server waits at most.
     * @return the command, which decodes the value and its key or `null` when the timeout ran out.
     * @since 1.0.0
     */
    public fun blockingPop(keys: List<Key>, end: ListEnd, timeout: Duration): BlockingCommand<Popped?> {
        val pop = command(blockingPopOf(end), ListDecoders.popped) {
            keys(keys)
            seconds(timeout)
        }
        return Timeouts.blocking(pop, timeout)
    }

    /**
     * `BLMOVE`: waits until [source] has a value, then moves it from [from] of [source] to [to] of [target].
     *
     * @param source the key of the list the value leaves.
     * @param target the key of the list the value joins.
     * @param from the end the value is taken from.
     * @param to the end the value is added at.
     * @param timeout how long the server waits at most.
     * @return the command, which decodes the value or `null` when the timeout ran out.
     * @since 1.0.0
     */
    public fun blockingMove(
        source: Key,
        target: Key,
        from: ListEnd,
        to: ListEnd,
        timeout: Duration,
    ): BlockingCommand<Value?> {
        val move = command("BLMOVE", ValueDecoders.nullableValue) {
            moved(source = source, target = target, from = from, to = to)
            seconds(timeout)
        }
        return Timeouts.blocking(move, timeout)
    }

    private fun CommandBuilder.moved(source: Key, target: Key, from: ListEnd, to: ListEnd) {
        key(source)
        key(target)
        token(tokenOf(from))
        token(tokenOf(to))
    }

    private fun tokenOf(end: ListEnd): String = when (end) {
        ListEnd.Left -> "LEFT"
        ListEnd.Right -> "RIGHT"
    }

    private fun pushOf(end: ListEnd): String = when (end) {
        ListEnd.Left -> "LPUSH"
        ListEnd.Right -> "RPUSH"
    }

    private fun popOf(end: ListEnd): String = when (end) {
        ListEnd.Left -> "LPOP"
        ListEnd.Right -> "RPOP"
    }

    private fun blockingPopOf(end: ListEnd): String = when (end) {
        ListEnd.Left -> "BLPOP"
        ListEnd.Right -> "BRPOP"
    }
}
