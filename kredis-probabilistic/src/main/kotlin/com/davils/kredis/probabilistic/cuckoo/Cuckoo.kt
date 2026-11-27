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

package com.davils.kredis.probabilistic.cuckoo

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.command.commandOf
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.probabilistic.FilterChunk
import com.davils.kredis.probabilistic.internal.Items
import com.davils.kredis.probabilistic.internal.SharedDecoders

/**
 * The commands of a cuckoo filter, which, unlike a Bloom filter, can delete items and count them. Every item travels
 * as one argument, so no item can change the structure of a command. A command whose input is invalid is never
 * built: its outcome is a `ClientFailure.Invalid` that reports every problem at once, under the codes of
 * [com.davils.kredis.probabilistic.ViolationCodes].
 *
 * @since 1.0.0
 */
public object Cuckoo {
    private const val SUBJECT: String = "cuckoo filter"

    /**
     * Creates a filter through `CF.RESERVE`.
     *
     * @param key the key of the filter.
     * @param capacity the number of items the filter holds, at least 1.
     * @param configure describes its buckets and how it grows.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun reserve(
        key: Key,
        capacity: Long,
        configure: CuckooReserveOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<Unit>, ClientFailure> {
        val builder = CuckooReserveOptionsBuilder(capacity)
        builder.configure()
        return builder.commandOf { options ->
            command("CF.RESERVE", Decoders.ok) {
                key(key)
                number(options.capacity)
                option("BUCKETSIZE", options.bucketSize)
                option("MAXITERATIONS", options.maxIterations)
                option("EXPANSION", options.expansion)
            }
        }
    }

    /**
     * Adds an item through `CF.ADD`, even if it may already be in the filter; running it twice adds it twice.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command; its value is whether the item was added.
     * @since 1.0.0
     */
    public fun add(key: Key, item: Value): Command<Boolean> = keyed(
        name = "CF.ADD",
        key = key,
        item = item,
        safety = Safety.Unsafe,
    )

    /**
     * Adds an item through `CF.ADDNX` unless it may already be in the filter.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command; its value is whether the item was added.
     * @since 1.0.0
     */
    public fun addIfAbsent(key: Key, item: Value): Command<Boolean> = keyed(
        name = "CF.ADDNX",
        key = key,
        item = item,
        safety = Safety.Idempotent,
    )

    /**
     * Adds items through `CF.INSERT`, creating the filter unless the options say otherwise.
     *
     * @param key the key of the filter.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @param configure describes the filter that is created.
     * @return the command, whose value tells for every item whether it was added, or why the input is invalid.
     * @since 1.0.0
     */
    public fun insert(
        key: Key,
        items: List<Value>,
        configure: CuckooInsertOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<List<Boolean>>, ClientFailure> = inserted(
        name = "CF.INSERT",
        key = key,
        items = items,
        decoder = SharedDecoders.booleans,
        configure = configure,
    )

    /**
     * Adds items through `CF.INSERTNX` unless they may already be in the filter, creating the filter unless the
     * options say otherwise.
     *
     * @param key the key of the filter.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @param configure describes the filter that is created.
     * @return the command, whose value tells for every item what was done with it, or why the input is invalid.
     * @since 1.0.0
     */
    public fun insertIfAbsent(
        key: Key,
        items: List<Value>,
        configure: CuckooInsertOptionsBuilder.() -> Unit = {},
    ): Outcome<Command<List<CuckooInsertion>>, ClientFailure> = inserted(
        name = "CF.INSERTNX",
        key = key,
        items = items,
        decoder = CuckooDecoders.insertions,
        configure = configure,
    )

    /**
     * Tells through `CF.EXISTS` whether an item may be in the filter.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command; its value is `false` only for an item that is surely not in the filter.
     * @since 1.0.0
     */
    public fun contains(key: Key, item: Value): Command<Boolean> = keyed(
        name = "CF.EXISTS",
        key = key,
        item = item,
        safety = Safety.ReadOnly,
    )

    /**
     * Tells through `CF.MEXISTS` for every item whether it may be in the filter.
     *
     * @param key the key of the filter.
     * @param items the items, 1 to `Limits.MAX_ITEMS`.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun containsMany(key: Key, items: List<Value>): Outcome<Command<List<Boolean>>, ClientFailure> =
        checked(SUBJECT, Items(items)) { input ->
            command("CF.MEXISTS", SharedDecoders.booleans, Safety.ReadOnly) {
                key(key)
                values(input.items)
            }
        }

    /**
     * Estimates through `CF.COUNT` how often an item was added.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command.
     * @since 1.0.0
     */
    public fun count(key: Key, item: Value): Command<Long> = command("CF.COUNT", Decoders.integer, Safety.ReadOnly) {
        key(key)
        value(item)
    }

    /**
     * Deletes one occurrence of an item through `CF.DEL`; running it twice deletes two occurrences.
     *
     * @param key the key of the filter.
     * @param item the item.
     * @return the command; its value is whether an occurrence was deleted.
     * @since 1.0.0
     */
    public fun delete(key: Key, item: Value): Command<Boolean> = keyed(
        name = "CF.DEL",
        key = key,
        item = item,
        safety = Safety.Unsafe,
    )

    /**
     * Describes a filter through `CF.INFO`.
     *
     * @param key the key of the filter.
     * @return the command.
     * @since 1.0.0
     */
    public fun info(key: Key): Command<CuckooInfo> =
        command("CF.INFO", CuckooDecoders.info, Safety.ReadOnly) { key(key) }

    /**
     * Reads a chunk of the dump of a filter through `CF.SCANDUMP`.
     *
     * @param key the key of the filter.
     * @param iterator 0 for the first chunk, and then the iterator of the chunk before.
     * @return the command.
     * @since 1.0.0
     */
    public fun dump(key: Key, iterator: Long = 0): Command<FilterChunk> =
        command("CF.SCANDUMP", SharedDecoders.chunk, Safety.ReadOnly) {
            key(key)
            number(iterator)
        }

    /**
     * Restores a chunk of a dump through `CF.LOADCHUNK`.
     *
     * @param key the key of the filter.
     * @param chunk the chunk, as [dump] read it.
     * @return the command.
     * @since 1.0.0
     */
    public fun load(key: Key, chunk: FilterChunk): Command<Unit> = command("CF.LOADCHUNK", Decoders.ok) {
        key(key)
        number(chunk.iterator)
        bytes(chunk.data)
    }

    private fun keyed(name: String, key: Key, item: Value, safety: Safety): Command<Boolean> =
        command(name, Decoders.boolean, safety) {
            key(key)
            value(item)
        }

    private fun <T> inserted(
        name: String,
        key: Key,
        items: List<Value>,
        decoder: Decoder<T>,
        configure: CuckooInsertOptionsBuilder.() -> Unit,
    ): Outcome<Command<T>, ClientFailure> {
        val builder = CuckooInsertOptionsBuilder(items)
        builder.configure()
        return builder.commandOf { options ->
            command(name, decoder) {
                key(key)
                option("CAPACITY", options.capacity)
                if (!options.isCreating) token("NOCREATE")
                token("ITEMS")
                values(options.items)
            }
        }
    }

    private fun CommandBuilder.option(name: String, value: Long?) {
        val present = value ?: return
        token(name)
        number(present)
    }
}
