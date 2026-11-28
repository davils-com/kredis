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

package com.davils.kredis.serialization.json

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.serialization.DecodeLimits
import com.davils.kredis.serialization.json.internal.JsonArguments
import com.davils.kredis.serialization.json.internal.JsonArguments.at
import com.davils.kredis.serialization.json.internal.JsonArguments.json
import com.davils.kredis.serialization.json.internal.JsonDecoders
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/**
 * The commands of the JSON documents of Redis, `JSON.*`, whose values are written and read through
 * kotlinx-serialization. Every value is encoded as one argument of its command and every reply is decoded within
 * [limits]; a reply that exceeds them or does not fit the serializer fails the command with a `ClientFailure.Decode`.
 * The commands are values and run on any `Commands`, such as a client, a transaction or a node of a cluster.
 *
 * @param format the JSON format of the values; `Json` by default.
 * @param limits the limits of decoding.
 * @since 1.0.0
 */
public class JsonDocuments(
    @PublishedApi internal val format: Json = Json,
    @PublishedApi internal val limits: DecodeLimits = DecodeLimits.DEFAULT,
) {
    /**
     * `JSON.SET`: writes [value] at [path] of the document at [key].
     *
     * @param T the type of the value.
     * @param key the key.
     * @param value the value.
     * @param serializer the serializer of the value.
     * @param path the path; the root by default.
     * @param condition when to write; always by default.
     * @return the command, which answers whether it wrote.
     * @since 1.0.0
     */
    public fun <T> set(
        key: Key,
        value: T,
        serializer: KSerializer<T>,
        path: JsonPath = JsonPath.ROOT,
        condition: JsonCondition = JsonCondition.Always,
    ): Command<Boolean> = command("JSON.SET", JsonDecoders.written, JsonArguments.safetyOf(condition)) {
        at(key, path)
        json(format, value, serializer)
        condition.token?.let(::token)
    }

    /**
     * `JSON.SET` for a type with a serializer.
     *
     * @param T the type of the value.
     * @param key the key.
     * @param value the value.
     * @param path the path; the root by default.
     * @param condition when to write; always by default.
     * @return the command.
     * @since 1.0.0
     */
    public inline fun <reified T> set(
        key: Key,
        value: T,
        path: JsonPath = JsonPath.ROOT,
        condition: JsonCondition = JsonCondition.Always,
    ): Command<Boolean> = set(key = key, value = value, serializer = serializer(), path = path, condition = condition)

    /**
     * `JSON.MSET`: writes every value at [path] of its document, atomically.
     *
     * @param T the type of the values.
     * @param values the values by key.
     * @param serializer the serializer of the values.
     * @param path the path; the root by default.
     * @return the command.
     * @since 1.0.0
     */
    public fun <T> setMany(
        values: Map<Key, T>,
        serializer: KSerializer<T>,
        path: JsonPath = JsonPath.ROOT,
    ): Command<Unit> = command("JSON.MSET", Decoders.ok, Safety.Idempotent) {
        values.forEach { (key, value) ->
            at(key, path)
            json(format, value, serializer)
        }
    }

    /**
     * `JSON.MERGE`: merges [value] into the value at [path] as RFC 7396 describes.
     *
     * @param T the type of the value.
     * @param key the key.
     * @param value the value.
     * @param serializer the serializer of the value.
     * @param path the path; the root by default.
     * @return the command.
     * @since 1.0.0
     */
    public fun <T> merge(
        key: Key,
        value: T,
        serializer: KSerializer<T>,
        path: JsonPath = JsonPath.ROOT,
    ): Command<Unit> = command("JSON.MERGE", Decoders.ok, Safety.Idempotent) {
        at(key, path)
        json(format, value, serializer)
    }

    /**
     * `JSON.GET`: reads every match of [path].
     *
     * @param T the type of a match.
     * @param key the key.
     * @param serializer the serializer of a match.
     * @param path the path; the root by default.
     * @return the command, which answers the matches, none for a missing key.
     * @since 1.0.0
     */
    public fun <T> get(key: Key, serializer: KSerializer<T>, path: JsonPath = JsonPath.ROOT): Command<List<T>> =
        command("JSON.GET", JsonDecoders.matches(format, serializer, limits), Safety.ReadOnly) { at(key, path) }

    /**
     * `JSON.GET` for a type with a serializer.
     *
     * @param T the type of a match.
     * @param key the key.
     * @param path the path; the root by default.
     * @return the command.
     * @since 1.0.0
     */
    public inline fun <reified T> get(key: Key, path: JsonPath = JsonPath.ROOT): Command<List<T>> =
        get(key = key, serializer = serializer<T>(), path = path)

    /**
     * `JSON.MGET`: reads the matches of [path] in every document.
     *
     * @param T the type of a match.
     * @param keys the keys.
     * @param serializer the serializer of a match.
     * @param path the path; the root by default.
     * @return the command, which answers the matches per key, `null` for a missing key.
     * @since 1.0.0
     */
    public fun <T> getMany(
        keys: List<Key>,
        serializer: KSerializer<T>,
        path: JsonPath = JsonPath.ROOT,
    ): Command<List<List<T>?>> = command(
        name = "JSON.MGET",
        decoder = JsonDecoders.elements(format, ListSerializer(serializer), limits),
        safety = Safety.ReadOnly,
    ) {
        keys(keys)
        token(path.expression)
    }

    /**
     * `JSON.ARRAPPEND`: appends [values] to every array at [path].
     *
     * @param T the type of the values.
     * @param key the key.
     * @param path the path.
     * @param values the values.
     * @param serializer the serializer of the values.
     * @return the command, which answers the new length per match, `null` for a match that is no array.
     * @since 1.0.0
     */
    public fun <T> appendToArray(
        key: Key,
        path: JsonPath,
        values: List<T>,
        serializer: KSerializer<T>,
    ): Command<List<Long?>> = command("JSON.ARRAPPEND", JsonDecoders.integers) {
        at(key, path)
        values.forEach { value -> json(format, value, serializer) }
    }

    /**
     * `JSON.ARRINSERT`: inserts [values] before [index] of every array at [path].
     *
     * @param T the type of the values.
     * @param key the key.
     * @param path the path.
     * @param index the index; negative from the end.
     * @param values the values.
     * @param serializer the serializer of the values.
     * @return the command, which answers the new length per match.
     * @since 1.0.0
     */
    public fun <T> insertIntoArray(
        key: Key,
        path: JsonPath,
        index: Long,
        values: List<T>,
        serializer: KSerializer<T>,
    ): Command<List<Long?>> = command("JSON.ARRINSERT", JsonDecoders.integers) {
        at(key, path)
        number(index)
        values.forEach { value -> json(format, value, serializer) }
    }

    /**
     * `JSON.ARRINDEX`: finds [value] in every array at [path].
     *
     * @param T the type of the value.
     * @param key the key.
     * @param path the path.
     * @param value the value.
     * @param serializer the serializer of the value.
     * @return the command, which answers the index per match, `-1` when it is not there.
     * @since 1.0.0
     */
    public fun <T> indexInArray(key: Key, path: JsonPath, value: T, serializer: KSerializer<T>): Command<List<Long?>> =
        command("JSON.ARRINDEX", JsonDecoders.integers, Safety.ReadOnly) {
            at(key, path)
            json(format, value, serializer)
        }

    /**
     * `JSON.ARRPOP`: removes and returns the element at [index] of every array at [path].
     *
     * @param T the type of the elements.
     * @param key the key.
     * @param path the path.
     * @param serializer the serializer of the elements.
     * @param index the index; the last element by default.
     * @return the command, which answers the element per match.
     * @since 1.0.0
     */
    public fun <T> popFromArray(
        key: Key,
        path: JsonPath,
        serializer: KSerializer<T>,
        index: Long = LAST,
    ): Command<List<T?>> = command("JSON.ARRPOP", JsonDecoders.elements(format, serializer, limits)) {
        at(key, path)
        number(index)
    }

    /**
     * `JSON.DEL`: deletes every match of [path].
     *
     * The command is idempotent, and so retried after a lost reply, only when [path] selects members by name alone,
     * such as `$.order.items` or the `['name']` of [JsonPath.child]: deleting them again deletes nothing more. A path
     * with an index, a slice, a filter or a union is unsafe, because a repeated `$.items[0]` deletes the next element.
     *
     * @param key the key.
     * @param path the path; the root by default, which deletes the key.
     * @return the command, which answers how many values it deleted.
     * @since 1.0.0
     */
    public fun delete(key: Key, path: JsonPath = JsonPath.ROOT): Command<Long> =
        command("JSON.DEL", Decoders.integer, JsonArguments.deletionSafetyOf(path)) { at(key, path) }

    /**
     * `JSON.CLEAR`: empties every array and object and zeroes every number at [path].
     *
     * @param key the key.
     * @param path the path; the root by default.
     * @return the command, which answers how many values it cleared.
     * @since 1.0.0
     */
    public fun clear(key: Key, path: JsonPath = JsonPath.ROOT): Command<Long> =
        command("JSON.CLEAR", Decoders.integer, Safety.Idempotent) { at(key, path) }

    /**
     * `JSON.TYPE`: the type of every match of [path].
     *
     * @param key the key.
     * @param path the path; the root by default.
     * @return the command.
     * @since 1.0.0
     */
    public fun type(key: Key, path: JsonPath = JsonPath.ROOT): Command<List<JsonType>> =
        command("JSON.TYPE", JsonDecoders.types, Safety.ReadOnly) { at(key, path) }

    /**
     * `JSON.TOGGLE`: flips every boolean at [path].
     *
     * @param key the key.
     * @param path the path.
     * @return the command, which answers the new value per match, `null` for a match that is no boolean.
     * @since 1.0.0
     */
    public fun toggle(key: Key, path: JsonPath): Command<List<Boolean?>> =
        command("JSON.TOGGLE", JsonDecoders.flags) { at(key, path) }

    /**
     * `JSON.NUMINCRBY`: adds [by] to every number at [path].
     *
     * @param key the key.
     * @param path the path.
     * @param by the increment; never NaN.
     * @return the command, which answers the new value per match.
     * @throws IllegalArgumentException if [by] is NaN.
     * @since 1.0.0
     */
    public fun increment(key: Key, path: JsonPath, by: Double): Command<List<Double?>> =
        command("JSON.NUMINCRBY", JsonDecoders.numbers(limits)) {
            at(key, path)
            number(by)
        }

    /**
     * `JSON.STRAPPEND`: appends [text] to every string at [path].
     *
     * @param key the key.
     * @param path the path.
     * @param text the text.
     * @return the command, which answers the new length per match.
     * @since 1.0.0
     */
    public fun appendToString(key: Key, path: JsonPath, text: String): Command<List<Long?>> =
        command("JSON.STRAPPEND", JsonDecoders.integers) {
            at(key, path)
            json(format, text, serializer<String>())
        }

    /**
     * `JSON.STRLEN`: the length of every string at [path].
     *
     * @param key the key.
     * @param path the path.
     * @return the command.
     * @since 1.0.0
     */
    public fun stringLength(key: Key, path: JsonPath): Command<List<Long?>> =
        command("JSON.STRLEN", JsonDecoders.integers, Safety.ReadOnly) { at(key, path) }

    /**
     * `JSON.ARRLEN`: the length of every array at [path].
     *
     * @param key the key.
     * @param path the path.
     * @return the command.
     * @since 1.0.0
     */
    public fun arrayLength(key: Key, path: JsonPath): Command<List<Long?>> =
        command("JSON.ARRLEN", JsonDecoders.integers, Safety.ReadOnly) { at(key, path) }

    /**
     * `JSON.ARRTRIM`: keeps only the elements from [start] to [stop] of every array at [path].
     *
     * The command is idempotent, and so retried after a lost reply, only when trimming again cannot remove more: from
     * the first element, with [start] `0` and [stop] `-1` or not negative, or to the last, with a negative [start] and
     * [stop] `-1`. Every other range is unsafe, because a repeated `1 -1` drops one more element each time.
     *
     * @param key the key.
     * @param path the path.
     * @param start the first index kept.
     * @param stop the last index kept.
     * @return the command, which answers the new length per match.
     * @since 1.0.0
     */
    public fun trimArray(key: Key, path: JsonPath, start: Long, stop: Long): Command<List<Long?>> =
        command("JSON.ARRTRIM", JsonDecoders.integers, JsonArguments.trimSafetyOf(start = start, stop = stop)) {
            at(key, path)
            number(start)
            number(stop)
        }

    /**
     * `JSON.OBJKEYS`: the keys of every object at [path].
     *
     * @param key the key.
     * @param path the path.
     * @return the command.
     * @since 1.0.0
     */
    public fun objectKeys(key: Key, path: JsonPath): Command<List<List<String>?>> =
        command("JSON.OBJKEYS", JsonDecoders.keys, Safety.ReadOnly) { at(key, path) }

    /**
     * `JSON.OBJLEN`: the number of keys of every object at [path].
     *
     * @param key the key.
     * @param path the path.
     * @return the command.
     * @since 1.0.0
     */
    public fun objectLength(key: Key, path: JsonPath): Command<List<Long?>> =
        command("JSON.OBJLEN", JsonDecoders.integers, Safety.ReadOnly) { at(key, path) }

    override fun toString(): String = "JsonDocuments($limits)"

    /**
     * The index of the last element.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The index of the last element of an array.
         *
         * @since 1.0.0
         */
        public const val LAST: Long = -1
    }
}
