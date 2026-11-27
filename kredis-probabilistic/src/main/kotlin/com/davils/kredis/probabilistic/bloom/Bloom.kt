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

package com.davils.kredis.probabilistic.bloom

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
import com.davils.kredis.probabilistic.FilterChunk
import com.davils.kredis.probabilistic.internal.Items
import com.davils.kredis.probabilistic.internal.SharedDecoders

/**
 * The commands of a Bloom filter, which tells whether an item may have been added or was surely never added. Every
 * item travels as one argument, so no item can change the structure of a command. A command whose input is invalid
 * is never built: its outcome is a `ClientFailure.Invalid` that reports every problem at once, under the codes of
 * [com.davils.kredis.probabilistic.ViolationCodes].
 *
 * @since 1.0.0
 */
public object Bloom {
    private const val SUBJECT: String = "Bloom filter"

    /**
     * Creates a filter through `BF.RESERVE`.
     *
     * @param key the key of the filter.
     * @param errorRate the rate of false positives, strictly between 0 and 1.
     * @param capacity the number of items the filter holds at that rate, at least 1.
     * @param configure describes how the filter grows.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun reserve(
        key: Key,
        errorRate: Double,
        capacity: Long,
        configure: BloomReserveOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<Unit>, ClientFailure> {
        val builder = BloomReserveOptionsBuilder(errorRate, capacity)
        builder.configure()
        return builder.commandOf { options ->
            command("BF.RESERVE", Decoders.ok) {
                key(key)
                number(options.errorRate)
                number(options.capacity)
                options.expansion?.let { factor ->
                    token("EXPANSION")
                    number(factor)
                }
                if (options.isNonScaling) token("NONSCALING")
            }
        }
    }

    /**
     * Adds an item through `BF.ADD`, creating the filter with the defaults of the server when it is missing.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command; its value is whether the item was new.
     * @since 1.0.0
     */
    public fun add(key: Key, item: Value): Command<Boolean> = command("BF.ADD", Decoders.boolean, Safety.Idempotent) {
        key(key)
        value(item)
    }

    /**
     * Adds items through `BF.MADD`.
     *
     * @param key the key of the filter.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @return the command, whose value tells for every item whether it was new, or why the input is invalid.
     * @since 1.0.0
     */
    public fun addMany(key: Key, items: List<Value>): Outcome<Command<List<Boolean>>, ClientFailure> =
        checked(SUBJECT, Items(items)) { input ->
            command("BF.MADD", SharedDecoders.booleans, Safety.Idempotent) {
                key(key)
                values(input.items)
            }
        }

    /**
     * Adds items through `BF.INSERT`, creating the filter unless the options say otherwise.
     *
     * @param key the key of the filter.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @param configure describes the filter that is created.
     * @return the command, whose value tells for every item whether it was new, or why the input is invalid.
     * @since 1.0.0
     */
    public fun insert(
        key: Key,
        items: List<Value>,
        configure: BloomInsertOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<List<Boolean>>, ClientFailure> {
        val builder = BloomInsertOptionsBuilder(items)
        builder.configure()
        return builder.commandOf { options ->
            command("BF.INSERT", SharedDecoders.booleans, Safety.Idempotent) {
                key(key)
                options.capacity?.let { size ->
                    token("CAPACITY")
                    number(size)
                }
                options.errorRate?.let { rate ->
                    token("ERROR")
                    number(rate)
                }
                options.expansion?.let { factor ->
                    token("EXPANSION")
                    number(factor)
                }
                if (!options.isCreating) token("NOCREATE")
                if (options.isNonScaling) token("NONSCALING")
                token("ITEMS")
                values(options.items)
            }
        }
    }

    /**
     * Tells through `BF.EXISTS` whether an item may have been added.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command; its value is `false` only for an item that was surely never added.
     * @since 1.0.0
     */
    public fun contains(key: Key, item: Value): Command<Boolean> =
        command("BF.EXISTS", Decoders.boolean, Safety.ReadOnly) {
            key(key)
            value(item)
        }

    /**
     * Tells through `BF.MEXISTS` for every item whether it may have been added.
     *
     * @param key the key of the filter.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun containsMany(key: Key, items: List<Value>): Outcome<Command<List<Boolean>>, ClientFailure> =
        checked(SUBJECT, Items(items)) { input ->
            command("BF.MEXISTS", SharedDecoders.booleans, Safety.ReadOnly) {
                key(key)
                values(input.items)
            }
        }

    /**
     * Estimates through `BF.CARD` how many items were added.
     *
     * @param key the key of the filter.
     * @return the command.
     * @since 1.0.0
     */
    public fun cardinality(key: Key): Command<Long> = command("BF.CARD", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * Describes a filter through `BF.INFO`.
     *
     * @param key the key of the filter.
     * @return the command.
     * @since 1.0.0
     */
    public fun info(key: Key): Command<BloomInfo> = command("BF.INFO", BloomDecoders.info, Safety.ReadOnly) { key(key) }

    /**
     * Reads a chunk of the dump of a filter through `BF.SCANDUMP`.
     *
     * @param key the key of the filter.
     * @param iterator 0 for the first chunk, and then the iterator of the chunk before.
     * @return the command.
     * @since 1.0.0
     */
    public fun dump(key: Key, iterator: Long = 0): Command<FilterChunk> =
        command("BF.SCANDUMP", SharedDecoders.chunk, Safety.ReadOnly) {
            key(key)
            number(iterator)
        }

    /**
     * Restores a chunk of a dump through `BF.LOADCHUNK`.
     *
     * @param key the key of the filter.
     * @param chunk the chunk, as [dump] read it.
     * @return the command.
     * @since 1.0.0
     */
    public fun load(key: Key, chunk: FilterChunk): Command<Unit> = command("BF.LOADCHUNK", Decoders.ok) {
        key(key)
        number(chunk.iterator)
        bytes(chunk.data)
    }
}
