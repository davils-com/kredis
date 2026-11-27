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

package com.davils.kredis.commands

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.condition
import com.davils.kredis.commands.internal.millisecondsOf
import com.davils.kredis.commands.key.KeyDecoders
import com.davils.kredis.commands.key.TimeToLive
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of hashes: `HSET`, `HGET`, `HGETALL`, `HINCRBY`, the expiry of fields and the like. Every function
 * only builds a command; run it through any `Commands`. Iterate a large hash with `Scans.hash`.
 *
 * @since 1.0.0
 */
public object Hashes {
    private const val FIELDS: String = "FIELDS"

    /**
     * `HSET`: stores every field of [fields] in the hash under [key].
     *
     * @param key the key.
     * @param fields the fields and their values; Redis refuses an empty map.
     * @return the command, which decodes how many fields were new.
     * @since 1.0.0
     */
    public fun set(key: Key, fields: Map<Value, Value>): Command<Long> =
        command("HSET", Decoders.integer, Safety.Idempotent) {
            key(key)
            fields.forEach { (field, value) ->
                value(field)
                value(value)
            }
        }

    /**
     * `HSETNX`: stores [value] in [field] if the field does not exist.
     *
     * @param key the key.
     * @param field the field.
     * @param value the value.
     * @return the command, which decodes whether the value was stored.
     * @since 1.0.0
     */
    public fun setIfAbsent(key: Key, field: Value, value: Value): Command<Boolean> =
        command("HSETNX", Decoders.boolean) {
            fielded(key, field)
            value(value)
        }

    /**
     * `HGET`: the value of [field].
     *
     * @param key the key.
     * @param field the field.
     * @return the command, which decodes the value or `null` when the field does not exist.
     * @since 1.0.0
     */
    public fun get(key: Key, field: Value): Command<Value?> =
        command("HGET", ValueDecoders.nullableValue, Safety.ReadOnly) { fielded(key, field) }

    /**
     * `HMGET`: the values of [fields].
     *
     * @param key the key.
     * @param fields the fields; Redis refuses an empty list.
     * @return the command, which decodes one value per field, `null` for a field that does not exist.
     * @since 1.0.0
     */
    public fun getMany(key: Key, fields: List<Value>): Command<List<Value?>> =
        command("HMGET", ValueDecoders.nullableValues, Safety.ReadOnly) {
            key(key)
            values(fields)
        }

    /**
     * `HGETALL`: every field of the hash and its value.
     *
     * @param key the key.
     * @return the command, which decodes the fields, empty for a missing key.
     * @since 1.0.0
     */
    public fun getAll(key: Key): Command<Map<Value, Value>> =
        command("HGETALL", ValueDecoders.valueMap, Safety.ReadOnly) { key(key) }

    /**
     * `HDEL`: deletes [fields].
     *
     * @param key the key.
     * @param fields the fields; Redis refuses an empty list.
     * @return the command, which decodes how many fields were deleted.
     * @since 1.0.0
     */
    public fun delete(key: Key, fields: List<Value>): Command<Long> =
        command("HDEL", Decoders.integer, Safety.Idempotent) {
            key(key)
            values(fields)
        }

    /**
     * `HEXISTS`: whether [field] exists.
     *
     * @param key the key.
     * @param field the field.
     * @return the command, which decodes whether the field exists.
     * @since 1.0.0
     */
    public fun exists(key: Key, field: Value): Command<Boolean> =
        command("HEXISTS", Decoders.boolean, Safety.ReadOnly) { fielded(key, field) }

    /**
     * `HINCRBY`: adds [by] to the integer in [field].
     *
     * @param key the key.
     * @param field the field.
     * @param by the amount, negative to decrement.
     * @return the command, which decodes the new value.
     * @since 1.0.0
     */
    public fun increment(key: Key, field: Value, by: Long = 1): Command<Long> = command("HINCRBY", Decoders.integer) {
        fielded(key, field)
        number(by)
    }

    /**
     * `HINCRBYFLOAT`: adds [by] to the number in [field].
     *
     * @param key the key.
     * @param field the field.
     * @param by the amount, negative to decrement.
     * @return the command, which decodes the new value.
     * @throws IllegalArgumentException if [by] is NaN, which Redis cannot read.
     * @since 1.0.0
     */
    public fun incrementDecimal(key: Key, field: Value, by: Double): Command<Double> =
        command("HINCRBYFLOAT", Decoders.decimal) {
            fielded(key, field)
            number(by)
        }

    /**
     * `HKEYS`: the names of every field.
     *
     * @param key the key.
     * @return the command, which decodes the fields.
     * @since 1.0.0
     */
    public fun fields(key: Key): Command<List<Value>> =
        command("HKEYS", ValueDecoders.values, Safety.ReadOnly) { key(key) }

    /**
     * `HVALS`: the values of every field.
     *
     * @param key the key.
     * @return the command, which decodes the values.
     * @since 1.0.0
     */
    public fun values(key: Key): Command<List<Value>> =
        command("HVALS", ValueDecoders.values, Safety.ReadOnly) { key(key) }

    /**
     * `HLEN`: how many fields the hash has.
     *
     * @param key the key.
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun length(key: Key): Command<Long> = command("HLEN", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * `HSTRLEN`: the length of the value in [field].
     *
     * @param key the key.
     * @param field the field.
     * @return the command, which decodes the length in bytes, zero for a missing field.
     * @since 1.0.0
     */
    public fun valueLength(key: Key, field: Value): Command<Long> =
        command("HSTRLEN", Decoders.integer, Safety.ReadOnly) { fielded(key, field) }

    /**
     * `HRANDFIELD`: random fields.
     *
     * @param key the key.
     * @param count how many fields; a negative count may name a field more than once.
     * @return the command, which decodes the fields, empty for a missing key.
     * @since 1.0.0
     */
    public fun randomFields(key: Key, count: Long): Command<List<Value>> =
        command("HRANDFIELD", ValueDecoders.valuesOrNil, Safety.ReadOnly) {
            key(key)
            number(count)
        }

    /**
     * `HPEXPIRE` or `HPEXPIREAT`: lets [fields] expire as [expiry] says.
     *
     * @param key the key.
     * @param fields the fields; Redis refuses an empty list.
     * @param expiry when the fields expire.
     * @param condition whether the expiry replaces the one a field has.
     * @return the command, which decodes one code per field as Redis answers it: `-2` for a missing field, `0` for
     *   a [condition] that did not hold, `1` for a set expiry and `2` for a field deleted by an expiry in the past.
     * @since 1.0.0
     */
    public fun expire(
        key: Key,
        fields: List<Value>,
        expiry: Expiry,
        condition: ExpireCondition = ExpireCondition.Always,
    ): Command<List<Long>> {
        val isRelative = expiry is Expiry.In
        val name = "HPEXPIRE".takeIf { isRelative } ?: "HPEXPIREAT"
        val safety = Safety.Unsafe.takeIf { isRelative } ?: Safety.Idempotent
        return command(name, ValueDecoders.integers, safety) {
            key(key)
            number(millisecondsOf(expiry))
            condition(condition)
            listed(fields)
        }
    }

    /**
     * `HPERSIST`: removes the expiry of [fields].
     *
     * @param key the key.
     * @param fields the fields; Redis refuses an empty list.
     * @return the command, which decodes one code per field: `-2` for a missing field, `-1` for a field without
     *   expiry and `1` for a removed expiry.
     * @since 1.0.0
     */
    public fun persist(key: Key, fields: List<Value>): Command<List<Long>> =
        command("HPERSIST", ValueDecoders.integers, Safety.Idempotent) {
            key(key)
            listed(fields)
        }

    /**
     * `HPTTL`: how long [fields] live on.
     *
     * @param key the key.
     * @param fields the fields; Redis refuses an empty list.
     * @return the command, which decodes one time to live per field.
     * @since 1.0.0
     */
    public fun timeToLive(key: Key, fields: List<Value>): Command<List<TimeToLive>> =
        command("HPTTL", KeyDecoders.timesToLive, Safety.ReadOnly) {
            key(key)
            listed(fields)
        }

    private fun CommandBuilder.listed(fields: List<Value>) {
        token(FIELDS)
        number(fields.size.toLong())
        values(fields)
    }

    private fun CommandBuilder.fielded(key: Key, field: Value) {
        key(key)
        value(field)
    }
}
