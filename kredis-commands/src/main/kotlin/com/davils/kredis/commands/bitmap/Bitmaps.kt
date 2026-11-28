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

package com.davils.kredis.commands.bitmap

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of bitmaps, which are strings read bit by bit: `SETBIT`, `GETBIT`, `BITCOUNT`, `BITPOS`, `BITOP` and
 * `BITFIELD`. Every function only builds a command; run it through any `Commands`.
 *
 * @since 1.0.0
 */
public object Bitmaps {
    private const val BIT: String = "BIT"
    private const val BYTE: String = "BYTE"
    private const val ONE: Long = 1
    private const val ZERO: Long = 0

    /**
     * `SETBIT`: sets or clears the bit at [offset].
     *
     * @param key the key.
     * @param offset the offset in bits, zero or more.
     * @param isSet whether the bit is set rather than cleared.
     * @return the command, which decodes whether the bit was set before.
     * @since 1.0.0
     */
    public fun set(key: Key, offset: Long, isSet: Boolean): Command<Boolean> =
        command("SETBIT", Decoders.boolean, Safety.Idempotent) {
            key(key)
            number(offset)
            number(bitOf(isSet))
        }

    /**
     * `GETBIT`: whether the bit at [offset] is set.
     *
     * @param key the key.
     * @param offset the offset in bits, zero or more.
     * @return the command, which decodes whether the bit is set.
     * @since 1.0.0
     */
    public fun get(key: Key, offset: Long): Command<Boolean> = command("GETBIT", Decoders.boolean, Safety.ReadOnly) {
        key(key)
        number(offset)
    }

    /**
     * `BITCOUNT`: how many bits are set.
     *
     * @param key the key.
     * @param range the range to count in, or `null` for the whole value.
     * @return the command, which decodes the count.
     * @since 1.0.0
     */
    public fun count(key: Key, range: BitRange? = null): Command<Long> =
        command("BITCOUNT", Decoders.integer, Safety.ReadOnly) {
            key(key)
            range?.let { present -> ranged(present) }
        }

    /**
     * `BITPOS`: the offset of the first bit that is set, or clear.
     *
     * @param key the key.
     * @param isSet whether a set bit is looked for rather than a clear one.
     * @param range the range to look in, or `null` for the whole value.
     * @return the command, which decodes the offset in bits or `-1` when there is none.
     * @since 1.0.0
     */
    public fun position(key: Key, isSet: Boolean, range: BitRange? = null): Command<Long> =
        command("BITPOS", Decoders.integer, Safety.ReadOnly) {
            key(key)
            number(bitOf(isSet))
            range?.let { present -> ranged(present) }
        }

    /**
     * `BITOP`: stores [operation] of [keys] under [target].
     *
     * The command is idempotent, and so retried after a lost reply, unless [target] is among [keys] for
     * [BitOperation.Not] or [BitOperation.Xor]: such an operation in place undoes itself when it runs twice, so it is
     * unsafe.
     *
     * @param operation the operation.
     * @param target the key of the result.
     * @param keys the sources; Redis refuses an empty list.
     * @return the command, which decodes the length of the result in bytes.
     * @since 1.0.0
     */
    public fun operate(operation: BitOperation, target: Key, keys: List<Key>): Command<Long> =
        command("BITOP", Decoders.integer, operationSafetyOf(operation = operation, target = target, keys = keys)) {
            token(tokenOf(operation))
            key(target)
            keys(keys)
        }

    /**
     * `BITFIELD`: runs [operations] on the fields of the value under [key], in order.
     *
     * @param key the key.
     * @param operations the operations.
     * @return the command, which decodes one integer per operation but [BitFieldOperation.Overflow], `null` where
     *   [BitFieldOverflow.Fail] stopped one.
     * @since 1.0.0
     */
    public fun field(key: Key, operations: List<BitFieldOperation>): Command<List<Long?>> =
        command("BITFIELD", ValueDecoders.nullableIntegers) {
            key(key)
            operations.forEach { operation -> operated(operation) }
        }

    private fun CommandBuilder.ranged(range: BitRange) {
        number(range.start)
        number(range.end)
        token(BIT.takeIf { range.isInBits } ?: BYTE)
    }

    private fun CommandBuilder.operated(operation: BitFieldOperation) {
        when (operation) {
            is BitFieldOperation.Get -> {
                located("GET", operation.type, operation.offset)
            }

            is BitFieldOperation.Set -> {
                located("SET", operation.type, operation.offset)
                number(operation.value)
            }

            is BitFieldOperation.Increment -> {
                located("INCRBY", operation.type, operation.offset)
                number(operation.by)
            }

            is BitFieldOperation.Overflow -> {
                token("OVERFLOW")
                token(tokenOf(operation.overflow))
            }
        }
    }

    private fun CommandBuilder.located(name: String, type: BitFieldType, offset: Long) {
        token(name)
        token(type.token)
        number(offset)
    }

    private fun operationSafetyOf(operation: BitOperation, target: Key, keys: List<Key>): Safety {
        val isUndoing = operation == BitOperation.Not || operation == BitOperation.Xor
        val isInPlace = target in keys
        return Safety.Unsafe.takeIf { isUndoing && isInPlace } ?: Safety.Idempotent
    }

    private fun tokenOf(operation: BitOperation): String = when (operation) {
        BitOperation.And -> "AND"
        BitOperation.Or -> "OR"
        BitOperation.Xor -> "XOR"
        BitOperation.Not -> "NOT"
    }

    private fun tokenOf(overflow: BitFieldOverflow): String = when (overflow) {
        BitFieldOverflow.Wrap -> "WRAP"
        BitFieldOverflow.Saturate -> "SAT"
        BitFieldOverflow.Fail -> "FAIL"
    }

    private fun bitOf(isSet: Boolean): Long = ONE.takeIf { isSet } ?: ZERO
}
