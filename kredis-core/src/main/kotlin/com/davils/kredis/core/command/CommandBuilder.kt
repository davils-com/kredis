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

package com.davils.kredis.core.command

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.codec.Numbers
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

/**
 * Collects the arguments of a command, in order.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class CommandBuilder internal constructor() {
    private val collected = mutableListOf<Argument>()

    internal val arguments: List<Argument> get() = collected.toList()

    /**
     * Adds a key.
     *
     * @param key the key.
     * @since 1.0.0
     */
    public fun key(key: Key) {
        collected += Argument.KeyArgument(key)
    }

    /**
     * Adds keys.
     *
     * @param keys the keys, in order.
     * @since 1.0.0
     */
    public fun keys(keys: Iterable<Key>) {
        keys.forEach(::key)
    }

    /**
     * Adds a value.
     *
     * @param value the value.
     * @since 1.0.0
     */
    public fun value(value: Value) {
        collected += Argument.Plain(value.bytes)
    }

    /**
     * Adds values.
     *
     * @param values the values, in order.
     * @since 1.0.0
     */
    public fun values(values: Iterable<Value>) {
        values.forEach(::value)
    }

    /**
     * Adds a value as [codec] encodes it.
     *
     * @param T the type of the value.
     * @param value the value.
     * @param codec the codec.
     * @since 1.0.0
     */
    public fun <T> value(value: T, codec: Codec<T>) {
        collected += Argument.Plain(codec.encode(value))
    }

    /**
     * Adds bytes.
     *
     * @param bytes the bytes.
     * @since 1.0.0
     */
    public fun bytes(bytes: ByteString) {
        collected += Argument.Plain(bytes)
    }

    /**
     * Adds a token of the command, such as `EX` or `WITHSCORES`.
     *
     * @param token the token.
     * @since 1.0.0
     */
    public fun token(token: String) {
        collected += Argument.Plain(token.encodeToByteString())
    }

    /**
     * Adds an integer in decimal digits.
     *
     * @param number the integer.
     * @since 1.0.0
     */
    public fun number(number: Long) {
        token(number.toString())
    }

    /**
     * Adds a double as Redis reads it, `+inf` and `-inf` included.
     *
     * @param number the double.
     * @throws IllegalArgumentException if [number] is NaN.
     * @since 1.0.0
     */
    public fun number(number: Double) {
        token(Numbers.text(number))
    }
}
