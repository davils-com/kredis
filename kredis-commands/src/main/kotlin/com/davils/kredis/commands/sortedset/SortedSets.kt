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

package com.davils.kredis.commands.sortedset

import com.davils.kredis.commands.internal.Timeouts
import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.flag
import com.davils.kredis.commands.internal.seconds
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration

/**
 * The commands of sorted sets: `ZADD`, `ZSCORE`, `ZRANGE`, `ZPOPMIN`, the blocking `BZPOPMIN` and `BZPOPMAX` and the
 * like. Every function only builds a command; run a plain one through any `Commands` and a blocking one through
 * `BlockingCommands`, which only an exclusive scope offers. Iterate a large sorted set with `Scans.sortedSet`.
 *
 * A score is a double; NaN is refused with an `IllegalArgumentException` when the command is built, since Redis
 * cannot read it. A blocking command waits at most its timeout: [Duration.INFINITE] and zero wait without limit, as
 * Redis reads zero, a positive timeout below one millisecond waits one millisecond and a negative timeout is refused
 * by the server.
 *
 * @since 1.0.0
 */
public object SortedSets {
    private const val RANK: String = "ZRANK"
    private const val REVERSE_RANK: String = "ZREVRANK"

    private val conditions: Map<AddCondition, List<String>> = mapOf(
        AddCondition.Always to emptyList(),
        AddCondition.IfAbsent to listOf("NX"),
        AddCondition.IfPresent to listOf("XX"),
        AddCondition.IfGreater to listOf("GT"),
        AddCondition.IfLess to listOf("LT"),
        AddCondition.IfPresentAndGreater to listOf("XX", "GT"),
        AddCondition.IfPresentAndLess to listOf("XX", "LT"),
    )

    /**
     * `ZADD`: adds [members] with their scores to the sorted set under [key], or updates their scores.
     *
     * @param key the key.
     * @param members the members and their scores; Redis refuses an empty map.
     * @param condition which members are added or updated.
     * @param isCountingChanges whether the answer counts updated members too, as `CH` does.
     * @return the command, which decodes how many members were added, or changed with [isCountingChanges].
     * @throws IllegalArgumentException if a score is NaN.
     * @since 1.0.0
     */
    public fun add(
        key: Key,
        members: Map<Value, Double>,
        condition: AddCondition = AddCondition.Always,
        isCountingChanges: Boolean = false,
    ): Command<Long> = command("ZADD", Decoders.integer, Safety.Idempotent) {
        key(key)
        conditions.getValue(condition).forEach { word -> token(word) }
        flag("CH", isCountingChanges)
        members.forEach { (member, score) ->
            number(score)
            value(member)
        }
    }

    /**
     * `ZINCRBY`: adds [by] to the score of [member].
     *
     * @param key the key.
     * @param member the member, added with the score [by] if it is missing.
     * @param by the amount.
     * @return the command, which decodes the new score.
     * @throws IllegalArgumentException if [by] is NaN.
     * @since 1.0.0
     */
    public fun increment(key: Key, member: Value, by: Double): Command<Double> = command("ZINCRBY", Decoders.decimal) {
        key(key)
        number(by)
        value(member)
    }

    /**
     * `ZREM`: removes [members].
     *
     * @param key the key.
     * @param members the members; Redis refuses an empty list.
     * @return the command, which decodes how many members were removed.
     * @since 1.0.0
     */
    public fun remove(key: Key, members: List<Value>): Command<Long> =
        command("ZREM", Decoders.integer, Safety.Idempotent) {
            key(key)
            values(members)
        }

    /**
     * `ZSCORE`: the score of [member].
     *
     * @param key the key.
     * @param member the member.
     * @return the command, which decodes the score or `null` for a missing member.
     * @since 1.0.0
     */
    public fun score(key: Key, member: Value): Command<Double?> =
        command("ZSCORE", ValueDecoders.nullableDecimal, Safety.ReadOnly) {
            key(key)
            value(member)
        }

    /**
     * `ZMSCORE`: the scores of [members].
     *
     * @param key the key.
     * @param members the members; Redis refuses an empty list.
     * @return the command, which decodes one score per member, `null` for a missing member.
     * @since 1.0.0
     */
    public fun scores(key: Key, members: List<Value>): Command<List<Double?>> =
        command("ZMSCORE", ValueDecoders.nullableDecimals, Safety.ReadOnly) {
            key(key)
            values(members)
        }

    /**
     * `ZCARD`: how many members the sorted set has.
     *
     * @param key the key.
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun size(key: Key): Command<Long> = command("ZCARD", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * `ZCOUNT`: how many members have a score between [min] and [max].
     *
     * @param key the key.
     * @param min the lower bound.
     * @param max the upper bound.
     * @return the command, which decodes the count.
     * @throws IllegalArgumentException if a bound is NaN.
     * @since 1.0.0
     */
    public fun count(key: Key, min: ScoreBound, max: ScoreBound): Command<Long> =
        command("ZCOUNT", Decoders.integer, Safety.ReadOnly) {
            key(key)
            score(min)
            score(max)
        }

    /**
     * `ZRANGE`: the members in [range].
     *
     * @param key the key.
     * @param range the range, its bounds from low to high.
     * @param isReversed whether the members come from the highest score to the lowest.
     * @return the command, which decodes the members.
     * @throws IllegalArgumentException if a bound is NaN.
     * @since 1.0.0
     */
    public fun range(key: Key, range: Range, isReversed: Boolean = false): Command<List<Value>> =
        ranged(key = key, range = range, isReversed = isReversed, decoder = ValueDecoders.values, isScored = false)

    /**
     * `ZRANGE … WITHSCORES`: the members in [range] with their scores.
     *
     * @param key the key.
     * @param range the range, its bounds from low to high.
     * @param isReversed whether the members come from the highest score to the lowest.
     * @return the command, which decodes the members and their scores, from RESP2 and RESP3 alike.
     * @throws IllegalArgumentException if a bound is NaN.
     * @since 1.0.0
     */
    public fun rangeWithScores(key: Key, range: ScoredRange, isReversed: Boolean = false): Command<List<Scored>> =
        ranged(key = key, range = range, isReversed = isReversed, decoder = ScoredDecoders.scored, isScored = true)

    /**
     * `ZRANK` or `ZREVRANK`: the rank of [member].
     *
     * @param key the key.
     * @param member the member.
     * @param isReversed whether ranks count from the highest score.
     * @return the command, which decodes the rank or `null` for a missing member.
     * @since 1.0.0
     */
    public fun rank(key: Key, member: Value, isReversed: Boolean = false): Command<Long?> = command(
        name = REVERSE_RANK.takeIf { isReversed } ?: RANK,
        decoder = ValueDecoders.nullableInteger,
        safety = Safety.ReadOnly,
    ) {
        key(key)
        value(member)
    }

    /**
     * `ZPOPMIN`: removes and answers the members of the lowest scores.
     *
     * @param key the key.
     * @param count how many members.
     * @return the command, which decodes the members and their scores.
     * @since 1.0.0
     */
    public fun popMin(key: Key, count: Long = 1): Command<List<Scored>> = popped("ZPOPMIN", key, count)

    /**
     * `ZPOPMAX`: removes and answers the members of the highest scores.
     *
     * @param key the key.
     * @param count how many members.
     * @return the command, which decodes the members and their scores.
     * @since 1.0.0
     */
    public fun popMax(key: Key, count: Long = 1): Command<List<Scored>> = popped("ZPOPMAX", key, count)

    /**
     * `BZPOPMIN`: waits until one of [keys] has a member, then removes and answers the one of the lowest score.
     *
     * @param keys the keys, in the order they are tried; Redis refuses an empty list.
     * @param timeout how long the server waits at most.
     * @return the command, which decodes the member and its key or `null` when the timeout ran out.
     * @since 1.0.0
     */
    public fun blockingPopMin(keys: List<Key>, timeout: Duration): BlockingCommand<KeyedScored?> =
        blockingPopped("BZPOPMIN", keys, timeout)

    /**
     * `BZPOPMAX`: waits until one of [keys] has a member, then removes and answers the one of the highest score.
     *
     * @param keys the keys, in the order they are tried; Redis refuses an empty list.
     * @param timeout how long the server waits at most.
     * @return the command, which decodes the member and its key or `null` when the timeout ran out.
     * @since 1.0.0
     */
    public fun blockingPopMax(keys: List<Key>, timeout: Duration): BlockingCommand<KeyedScored?> =
        blockingPopped("BZPOPMAX", keys, timeout)

    private fun <T> ranged(
        key: Key,
        range: Range,
        isReversed: Boolean,
        decoder: Decoder<T>,
        isScored: Boolean,
    ): Command<T> = command("ZRANGE", decoder, Safety.ReadOnly) {
        key(key)
        range(range, isReversed)
        flag("REV", isReversed)
        limited(range)
        flag("WITHSCORES", isScored)
    }

    private fun popped(name: String, key: Key, count: Long): Command<List<Scored>> =
        command(name, ScoredDecoders.scored) {
            key(key)
            number(count)
        }

    private fun blockingPopped(name: String, keys: List<Key>, timeout: Duration): BlockingCommand<KeyedScored?> {
        val pop = command(name, ScoredDecoders.keyed) {
            keys(keys)
            seconds(timeout)
        }
        return Timeouts.blocking(pop, timeout)
    }
}
