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

package com.davils.kredis.probabilistic.digest

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.command.commandOf
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.probabilistic.internal.ANY_NUMBER
import com.davils.kredis.probabilistic.internal.FRACTION
import com.davils.kredis.probabilistic.internal.Observations
import com.davils.kredis.probabilistic.internal.Ranks
import com.davils.kredis.probabilistic.internal.SharedDecoders

/**
 * The commands of a t-digest, which estimates quantiles and ranks of a stream of numbers. NaN is never sent, because
 * Redis cannot read it. A command whose input is invalid is never built: its outcome is a `ClientFailure.Invalid`
 * that reports every problem at once, under the codes of [com.davils.kredis.probabilistic.ViolationCodes].
 *
 * @since 1.0.0
 */
public object Digest {
    private const val SUBJECT: String = "t-digest"

    /**
     * Creates a t-digest through `TDIGEST.CREATE`.
     *
     * @param key the key of the t-digest.
     * @param compression the compression, at least 1, or `null` for the default of the server.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun create(key: Key, compression: Long? = null): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Creation(compression)) { input ->
            command("TDIGEST.CREATE", Decoders.ok) {
                key(key)
                input.compression?.let { factor ->
                    token("COMPRESSION")
                    number(factor)
                }
            }
        }

    /**
     * Empties a t-digest through `TDIGEST.RESET`.
     *
     * @param key the key of the t-digest.
     * @return the command.
     * @since 1.0.0
     */
    public fun reset(key: Key): Command<Unit> = command("TDIGEST.RESET", Decoders.ok, Safety.Idempotent) { key(key) }

    /**
     * Adds observations through `TDIGEST.ADD`; running it twice adds them twice.
     *
     * @param key the key of the t-digest.
     * @param values the observations, 1 to `Limits.MAX_ITEMS`, none NaN.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun add(key: Key, values: List<Double>): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Observations(values, ANY_NUMBER)) { input ->
            command("TDIGEST.ADD", Decoders.ok) {
                key(key)
                input.values.forEach(::number)
            }
        }

    /**
     * Merges t-digests into [destination] through `TDIGEST.MERGE`.
     *
     * @param destination the key of the t-digest that receives the merge.
     * @param sources the keys of the t-digests to merge, 1 to `Limits.MAX_ITEMS`.
     * @param configure describes the merged t-digest.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun merge(
        destination: Key,
        sources: List<Key>,
        configure: DigestMergeOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<Unit>, ClientFailure> {
        val builder = DigestMergeOptionsBuilder(sources)
        builder.configure()
        return builder.commandOf { options ->
            command("TDIGEST.MERGE", Decoders.ok) {
                key(destination)
                number(options.sources.size.toLong())
                keys(options.sources)
                options.compression?.let { factor ->
                    token("COMPRESSION")
                    number(factor)
                }
                if (options.isOverriding) token("OVERRIDE")
            }
        }
    }

    /**
     * Reads the smallest observation through `TDIGEST.MIN`.
     *
     * @param key the key of the t-digest.
     * @return the command; its value is NaN for an empty t-digest.
     * @since 1.0.0
     */
    public fun min(key: Key): Command<Double> = read("TDIGEST.MIN", key, Decoders.decimal)

    /**
     * Reads the largest observation through `TDIGEST.MAX`.
     *
     * @param key the key of the t-digest.
     * @return the command; its value is NaN for an empty t-digest.
     * @since 1.0.0
     */
    public fun max(key: Key): Command<Double> = read("TDIGEST.MAX", key, Decoders.decimal)

    /**
     * Estimates quantiles through `TDIGEST.QUANTILE`.
     *
     * @param key the key of the t-digest.
     * @param fractions the fractions, 1 to `Limits.MAX_ITEMS`, each between 0 and 1.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun quantiles(key: Key, fractions: List<Double>): Outcome<Command<List<Double>>, ClientFailure> = observed(
        name = "TDIGEST.QUANTILE",
        key = key,
        input = Observations(fractions, FRACTION),
        decoder = SharedDecoders.decimals,
    )

    /**
     * Estimates through `TDIGEST.CDF` for every value the fraction of observations at or below it.
     *
     * @param key the key of the t-digest.
     * @param values the values, 1 to `Limits.MAX_ITEMS`, none NaN.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun cumulative(key: Key, values: List<Double>): Outcome<Command<List<Double>>, ClientFailure> = observed(
        name = "TDIGEST.CDF",
        key = key,
        input = Observations(values, ANY_NUMBER),
        decoder = SharedDecoders.decimals,
    )

    /**
     * Estimates the ranks of values through `TDIGEST.RANK`, or through `TDIGEST.REVRANK` from the largest
     * observation down.
     *
     * @param key the key of the t-digest.
     * @param values the values, 1 to `Limits.MAX_ITEMS`, none NaN.
     * @param isReversed whether ranks count from the largest observation.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun ranks(
        key: Key,
        values: List<Double>,
        isReversed: Boolean = false,
    ): Outcome<Command<List<Long>>, ClientFailure> = observed(
        name = nameOf(forward = "TDIGEST.RANK", backward = "TDIGEST.REVRANK", isReversed = isReversed),
        key = key,
        input = Observations(values, ANY_NUMBER),
        decoder = SharedDecoders.integers,
    )

    /**
     * Estimates the values at ranks through `TDIGEST.BYRANK`, or through `TDIGEST.BYREVRANK` from the largest
     * observation down.
     *
     * @param key the key of the t-digest.
     * @param ranks the ranks, 1 to `Limits.MAX_ITEMS`, none negative.
     * @param isReversed whether ranks count from the largest observation.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun valuesAt(
        key: Key,
        ranks: List<Long>,
        isReversed: Boolean = false,
    ): Outcome<Command<List<Double>>, ClientFailure> = checked(SUBJECT, Ranks(ranks)) { input ->
        read(
            nameOf(forward = "TDIGEST.BYRANK", backward = "TDIGEST.BYREVRANK", isReversed = isReversed),
            key,
            SharedDecoders.decimals,
        ) {
            input.ranks.forEach(::number)
        }
    }

    /**
     * Estimates through `TDIGEST.TRIMMED_MEAN` the mean of the observations between two fractions.
     *
     * @param key the key of the t-digest.
     * @param low the lower fraction, between 0 and 1.
     * @param high the upper fraction, between 0 and 1 and above [low].
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun trimmedMean(key: Key, low: Double, high: Double): Outcome<Command<Double>, ClientFailure> =
        checked(SUBJECT, TrimmedMean(low, high)) { input ->
            read("TDIGEST.TRIMMED_MEAN", key, Decoders.decimal) {
                number(input.low)
                number(input.high)
            }
        }

    /**
     * Describes a t-digest through `TDIGEST.INFO`.
     *
     * @param key the key of the t-digest.
     * @return the command.
     * @since 1.0.0
     */
    public fun info(key: Key): Command<DigestInfo> = read("TDIGEST.INFO", key, DigestDecoders.info)

    private fun <T> observed(
        name: String,
        key: Key,
        input: Observations,
        decoder: Decoder<T>,
    ): Outcome<Command<T>, ClientFailure> = checked(SUBJECT, input) { checked ->
        read(name, key, decoder) { checked.values.forEach(::number) }
    }

    private fun <T> read(
        name: String,
        key: Key,
        decoder: Decoder<T>,
        arguments: CommandBuilder.() -> Unit = {},
    ): Command<T> = command(name, decoder, Safety.ReadOnly) {
        key(key)
        arguments()
    }

    private fun nameOf(forward: String, backward: String, isReversed: Boolean): String =
        backward.takeIf { isReversed } ?: forward
}
