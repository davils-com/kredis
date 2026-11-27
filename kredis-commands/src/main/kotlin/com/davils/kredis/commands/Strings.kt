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
import com.davils.kredis.commands.internal.expiring
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of strings: `GET`, `SET`, `MGET`, `INCRBY`, `APPEND` and the like. Every function only builds a
 * command; run it through any `Commands`.
 *
 * @since 1.0.0
 */
public object Strings {
    private const val RELATIVE: String = "PX"
    private const val ABSOLUTE: String = "PXAT"
    private const val KEEP: String = "KEEPTTL"

    /**
     * `GET`: the value of [key].
     *
     * @param key the key.
     * @return the command, which decodes the value or `null` when the key does not exist.
     * @since 1.0.0
     */
    public fun get(key: Key): Command<Value?> = command(
        "GET",
        ValueDecoders.nullableValue,
        Safety.ReadOnly,
    ) { key(key) }

    /**
     * `GETDEL`: the value of [key], which is deleted.
     *
     * @param key the key.
     * @return the command, which decodes the value or `null` when the key does not exist.
     * @since 1.0.0
     */
    public fun getDelete(key: Key): Command<Value?> = command("GETDEL", ValueDecoders.nullableValue) { key(key) }

    /**
     * `GETEX`: the value of [key], which expires as [expiry] says.
     *
     * @param key the key.
     * @param expiry when the key expires.
     * @return the command, which decodes the value or `null` when the key does not exist.
     * @since 1.0.0
     */
    public fun getAndExpire(key: Key, expiry: Expiry): Command<Value?> =
        command("GETEX", ValueDecoders.nullableValue, safetyOf(expiry)) {
            key(key)
            expiring(expiry = expiry, relative = RELATIVE, absolute = ABSOLUTE)
        }

    /**
     * `GETEX … PERSIST`: the value of [key], whose time to live is removed.
     *
     * @param key the key.
     * @return the command, which decodes the value or `null` when the key does not exist.
     * @since 1.0.0
     */
    public fun getAndPersist(key: Key): Command<Value?> =
        command("GETEX", ValueDecoders.nullableValue, Safety.Idempotent) {
            key(key)
            token("PERSIST")
        }

    /**
     * `SET`: stores [value] under [key].
     *
     * @param key the key.
     * @param value the value.
     * @param lifetime a new expiry, [Lifetime.Kept] to keep the time to live the key has, or `null` to remove it.
     * @param condition whether the key must or must not exist.
     * @return the command, which decodes whether the value was stored; `false` means [condition] did not hold.
     * @since 1.0.0
     */
    public fun set(
        key: Key,
        value: Value,
        lifetime: Lifetime? = null,
        condition: Condition = Condition.Always,
    ): Command<Boolean> = command("SET", ValueDecoders.okOrNil, safetyOf(lifetime, condition)) {
        written(key = key, value = value, lifetime = lifetime, condition = condition)
    }

    /**
     * `SET … GET`: stores [value] under [key] and answers the value it replaced.
     *
     * @param key the key.
     * @param value the value.
     * @param lifetime a new expiry, [Lifetime.Kept] to keep the time to live the key has, or `null` to remove it.
     * @param condition whether the key must or must not exist.
     * @return the command, which decodes the old value or `null` when there was none.
     * @since 1.0.0
     */
    public fun setAndGet(
        key: Key,
        value: Value,
        lifetime: Lifetime? = null,
        condition: Condition = Condition.Always,
    ): Command<Value?> = command("SET", ValueDecoders.nullableValue) {
        written(key = key, value = value, lifetime = lifetime, condition = condition)
        token("GET")
    }

    /**
     * `MGET`: the values of [keys].
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes one value per key, `null` for a key that does not exist.
     * @since 1.0.0
     */
    public fun getMany(keys: List<Key>): Command<List<Value?>> =
        command("MGET", ValueDecoders.nullableValues, Safety.ReadOnly) { keys(keys) }

    /**
     * `MSET`: stores every entry of [entries].
     *
     * @param entries the keys and their values; Redis refuses an empty map.
     * @return the command.
     * @since 1.0.0
     */
    public fun setMany(entries: Map<Key, Value>): Command<Unit> =
        command("MSET", Decoders.ok, Safety.Idempotent) { pairs(entries) }

    /**
     * `MSETNX`: stores every entry of [entries] if none of the keys exists.
     *
     * @param entries the keys and their values; Redis refuses an empty map.
     * @return the command, which decodes whether the entries were stored.
     * @since 1.0.0
     */
    public fun setManyIfAbsent(entries: Map<Key, Value>): Command<Boolean> =
        command("MSETNX", Decoders.boolean) { pairs(entries) }

    /**
     * `INCRBY`: adds [by] to the integer under [key].
     *
     * @param key the key.
     * @param by the amount, negative to decrement.
     * @return the command, which decodes the new value.
     * @since 1.0.0
     */
    public fun increment(key: Key, by: Long = 1): Command<Long> = command("INCRBY", Decoders.integer) {
        key(key)
        number(by)
    }

    /**
     * `INCRBYFLOAT`: adds [by] to the number under [key].
     *
     * @param key the key.
     * @param by the amount, negative to decrement.
     * @return the command, which decodes the new value.
     * @throws IllegalArgumentException if [by] is NaN, which Redis cannot read.
     * @since 1.0.0
     */
    public fun incrementDecimal(key: Key, by: Double): Command<Double> = command("INCRBYFLOAT", Decoders.decimal) {
        key(key)
        number(by)
    }

    /**
     * `APPEND`: appends [value] to the value under [key].
     *
     * @param key the key.
     * @param value the bytes to append.
     * @return the command, which decodes the new length.
     * @since 1.0.0
     */
    public fun append(key: Key, value: Value): Command<Long> = command("APPEND", Decoders.integer) {
        key(key)
        value(value)
    }

    /**
     * `STRLEN`: the length of the value under [key].
     *
     * @param key the key.
     * @return the command, which decodes the length in bytes, zero for a key that does not exist.
     * @since 1.0.0
     */
    public fun length(key: Key): Command<Long> = command("STRLEN", Decoders.integer, Safety.ReadOnly) { key(key) }

    /**
     * `GETRANGE`: the bytes of the value under [key] from [start] to [end], both included.
     *
     * @param key the key.
     * @param start the first offset; negative offsets count from the end.
     * @param end the last offset; negative offsets count from the end.
     * @return the command, which decodes the bytes.
     * @since 1.0.0
     */
    public fun getRange(key: Key, start: Long, end: Long): Command<Value> =
        command("GETRANGE", ValueDecoders.value, Safety.ReadOnly) {
            key(key)
            number(start)
            number(end)
        }

    /**
     * `SETRANGE`: overwrites the value under [key] with [value] from [offset] on.
     *
     * @param key the key.
     * @param offset the offset, zero or more.
     * @param value the bytes.
     * @return the command, which decodes the new length.
     * @since 1.0.0
     */
    public fun setRange(key: Key, offset: Long, value: Value): Command<Long> =
        command("SETRANGE", Decoders.integer, Safety.Idempotent) {
            key(key)
            number(offset)
            value(value)
        }

    private fun CommandBuilder.written(key: Key, value: Value, lifetime: Lifetime?, condition: Condition) {
        key(key)
        value(value)
        lifetime?.let { present -> living(present) }
        condition(condition)
    }

    private fun CommandBuilder.living(lifetime: Lifetime) {
        when (lifetime) {
            is Expiry -> expiring(expiry = lifetime, relative = RELATIVE, absolute = ABSOLUTE)
            Lifetime.Kept -> token(KEEP)
        }
    }

    private fun CommandBuilder.pairs(entries: Map<Key, Value>) {
        entries.forEach { (key, value) ->
            key(key)
            value(value)
        }
    }

    private fun safetyOf(expiry: Expiry): Safety {
        if (expiry is Expiry.In) return Safety.Unsafe
        return Safety.Idempotent
    }

    private fun safetyOf(lifetime: Lifetime?, condition: Condition): Safety {
        val isRepeatable = condition == Condition.Always && lifetime !is Expiry.In
        return Safety.Idempotent.takeIf { isRepeatable } ?: Safety.Unsafe
    }
}
