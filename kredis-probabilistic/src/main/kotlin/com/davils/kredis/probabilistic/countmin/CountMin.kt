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

package com.davils.kredis.probabilistic.countmin

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.probabilistic.internal.Counts
import com.davils.kredis.probabilistic.internal.Items
import com.davils.kredis.probabilistic.internal.Merge
import com.davils.kredis.probabilistic.internal.SharedDecoders

/**
 * The commands of a count-min sketch, which estimates how often an item occurred and never estimates too low. Every
 * item travels as one argument, so no item can change the structure of a command. A command whose input is invalid
 * is never built: its outcome is a `ClientFailure.Invalid` that reports every problem at once, under the codes of
 * [com.davils.kredis.probabilistic.ViolationCodes].
 *
 * @since 1.0.0
 */
public object CountMin {
    private const val SUBJECT: String = "count-min sketch"

    /**
     * Creates a sketch of the given size through `CMS.INITBYDIM`.
     *
     * @param key the key of the sketch.
     * @param width the number of counters in a row, at least 1.
     * @param depth the number of rows, at least 1.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun createByDimensions(key: Key, width: Long, depth: Long): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, Dimensions(width, depth)) { input ->
            command("CMS.INITBYDIM", Decoders.ok) {
                key(key)
                number(input.width)
                number(input.depth)
            }
        }

    /**
     * Creates a sketch for the given accuracy through `CMS.INITBYPROB`.
     *
     * @param key the key of the sketch.
     * @param error the overestimate tolerated, as a fraction of the total count, strictly between 0 and 1.
     * @param probability the probability of an overestimate beyond it, strictly between 0 and 1.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun createByProbability(
        key: Key,
        error: Double,
        probability: Double,
    ): Outcome<Command<Unit>, ClientFailure> = checked(SUBJECT, Probabilities(error, probability)) { input ->
        command("CMS.INITBYPROB", Decoders.ok) {
            key(key)
            number(input.error)
            number(input.probability)
        }
    }

    /**
     * Increases the counts of items through `CMS.INCRBY`; running it twice increases them twice.
     *
     * @param key the key of the sketch.
     * @param counts the increment of every item, 1 to `Limits.MAX_ITEMS` items, none negative.
     * @return the command, whose value is the estimated count of every item after the increment, or why the input is
     *   invalid.
     * @since 1.0.0
     */
    public fun increment(key: Key, counts: Map<Value, Long>): Outcome<Command<List<Long>>, ClientFailure> =
        checked(SUBJECT, Counts(counts)) { input ->
            command("CMS.INCRBY", SharedDecoders.integers) {
                key(key)
                input.counts.forEach { (item, by) ->
                    value(item)
                    number(by)
                }
            }
        }

    /**
     * Estimates the counts of items through `CMS.QUERY`.
     *
     * @param key the key of the sketch.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun query(key: Key, items: List<Value>): Outcome<Command<List<Long>>, ClientFailure> =
        checked(SUBJECT, Items(items)) { input ->
            command("CMS.QUERY", SharedDecoders.integers, Safety.ReadOnly) {
                key(key)
                values(input.items)
            }
        }

    /**
     * Merges sketches of the same size into [destination] through `CMS.MERGE`.
     *
     * @param destination the key of the sketch that receives the sum.
     * @param sources the keys of the sketches to add up, 1 to `Limits.MAX_ITEMS`.
     * @param weights the factor of every source, or none for a factor of 1 each.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun merge(
        destination: Key,
        sources: List<Key>,
        weights: List<Long> = emptyList(),
    ): Outcome<Command<Unit>, ClientFailure> = checked(SUBJECT, Merge(sources, weights)) { input ->
        command("CMS.MERGE", Decoders.ok) {
            key(destination)
            number(input.sources.size.toLong())
            keys(input.sources)
            if (input.weights.isNotEmpty()) {
                token("WEIGHTS")
                input.weights.forEach(::number)
            }
        }
    }

    /**
     * Describes a sketch through `CMS.INFO`.
     *
     * @param key the key of the sketch.
     * @return the command.
     * @since 1.0.0
     */
    public fun info(key: Key): Command<CountMinInfo> =
        command("CMS.INFO", CountMinDecoders.info, Safety.ReadOnly) { key(key) }
}
