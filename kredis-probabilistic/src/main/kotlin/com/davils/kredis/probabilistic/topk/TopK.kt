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

package com.davils.kredis.probabilistic.topk

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.command.commandOf
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.probabilistic.internal.Counts
import com.davils.kredis.probabilistic.internal.Items
import com.davils.kredis.probabilistic.internal.SharedDecoders

/**
 * The commands of a top-k, which keeps the items that occur most often. Every item travels as one argument, so no
 * item can change the structure of a command. A command whose input is invalid is never built: its outcome is a
 * `ClientFailure.Invalid` that reports every problem at once, under the codes of
 * [com.davils.kredis.probabilistic.ViolationCodes].
 *
 * @since 1.0.0
 */
public object TopK {
    private const val SUBJECT: String = "top-k"

    /**
     * Creates a top-k through `TOPK.RESERVE`.
     *
     * @param key the key of the top-k.
     * @param k the number of items it keeps, at least 1.
     * @param configure describes the sketch behind it.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun reserve(
        key: Key,
        k: Long,
        configure: TopKReserveOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<Unit>, ClientFailure> {
        val builder = TopKReserveOptionsBuilder(k)
        builder.configure()
        return builder.commandOf { options ->
            command("TOPK.RESERVE", Decoders.ok) {
                key(key)
                number(options.k)
                options.width?.let { width -> number(width) }
                options.depth?.let { depth -> number(depth) }
                options.decay?.let { decay -> number(decay) }
            }
        }
    }

    /**
     * Adds items through `TOPK.ADD`.
     *
     * @param key the key of the top-k.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @return the command, whose value names for every item the item it pushed out of the top-k, or `null`, or why
     *   the input is invalid.
     * @since 1.0.0
     */
    public fun add(key: Key, items: List<Value>): Outcome<Command<List<Value?>>, ClientFailure> =
        checked(SUBJECT, Items(items)) { input ->
            command("TOPK.ADD", SharedDecoders.nullableValues) {
                key(key)
                values(input.items)
            }
        }

    /**
     * Increases the counts of items through `TOPK.INCRBY`; running it twice increases them twice.
     *
     * @param key the key of the top-k.
     * @param counts the increment of every item, 1 to `Limits.MAX_ITEMS` items, none negative.
     * @return the command, whose value names for every item the item it pushed out of the top-k, or `null`, or why
     *   the input is invalid.
     * @since 1.0.0
     */
    public fun increment(key: Key, counts: Map<Value, Long>): Outcome<Command<List<Value?>>, ClientFailure> =
        checked(SUBJECT, Counts(counts)) { input ->
            command("TOPK.INCRBY", SharedDecoders.nullableValues) {
                key(key)
                input.counts.forEach { (item, by) ->
                    value(item)
                    number(by)
                }
            }
        }

    /**
     * Tells through `TOPK.QUERY` for every item whether it is in the top-k.
     *
     * @param key the key of the top-k.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun contains(key: Key, items: List<Value>): Outcome<Command<List<Boolean>>, ClientFailure> =
        checked(SUBJECT, Items(items)) { input ->
            command("TOPK.QUERY", SharedDecoders.booleans, Safety.ReadOnly) {
                key(key)
                values(input.items)
            }
        }

    /**
     * Lists the items of the top-k with their counts through `TOPK.LIST`.
     *
     * @param key the key of the top-k.
     * @return the command.
     * @since 1.0.0
     */
    public fun items(key: Key): Command<List<TopKItem>> = command("TOPK.LIST", TopKDecoders.items, Safety.ReadOnly) {
        key(key)
        token("WITHCOUNT")
    }

    /**
     * Describes a top-k through `TOPK.INFO`.
     *
     * @param key the key of the top-k.
     * @return the command.
     * @since 1.0.0
     */
    public fun info(key: Key): Command<TopKInfo> = command("TOPK.INFO", TopKDecoders.info, Safety.ReadOnly) { key(key) }
}
