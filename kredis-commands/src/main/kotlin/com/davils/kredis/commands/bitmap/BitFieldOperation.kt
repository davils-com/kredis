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

/**
 * An operation of `BITFIELD`. Every operation but [Overflow] answers one integer, in order.
 *
 * @since 1.0.0
 */
public sealed interface BitFieldOperation {
    /**
     * Reads the field of [type] at [offset].
     *
     * @property type the type of the field.
     * @property offset the offset in bits.
     * @since 1.0.0
     */
    public class Get(public val type: BitFieldType, public val offset: Long) : BitFieldOperation {
        override fun equals(other: Any?): Boolean = other is Get && other.type == type && other.offset == offset

        override fun hashCode(): Int = type.hashCode() * HASH_FACTOR + offset.hashCode()

        override fun toString(): String = "Get($type, $offset)"
    }

    /**
     * Writes [value] to the field of [type] at [offset] and answers the old value.
     *
     * @property type the type of the field.
     * @property offset the offset in bits.
     * @property value the value.
     * @since 1.0.0
     */
    public class Set(public val type: BitFieldType, public val offset: Long, public val value: Long) :
        BitFieldOperation {
        override fun equals(other: Any?): Boolean =
            other is Set && other.type == type && other.offset == offset && other.value == value

        override fun hashCode(): Int = listOf(type, offset, value).hashCode()

        override fun toString(): String = "Set($type, $offset)"
    }

    /**
     * Adds [by] to the field of [type] at [offset] and answers the new value.
     *
     * @property type the type of the field.
     * @property offset the offset in bits.
     * @property by the amount, negative to decrement.
     * @since 1.0.0
     */
    public class Increment(public val type: BitFieldType, public val offset: Long, public val by: Long) :
        BitFieldOperation {
        override fun equals(other: Any?): Boolean =
            other is Increment && other.type == type && other.offset == offset && other.by == by

        override fun hashCode(): Int = listOf(type, offset, by).hashCode()

        override fun toString(): String = "Increment($type, $offset)"
    }

    /**
     * Decides what the operations after it do when they leave the range of their type.
     *
     * @property overflow what they do.
     * @since 1.0.0
     */
    public class Overflow(public val overflow: BitFieldOverflow) : BitFieldOperation {
        override fun equals(other: Any?): Boolean = other is Overflow && other.overflow == overflow

        override fun hashCode(): Int = overflow.hashCode()

        override fun toString(): String = "Overflow($overflow)"
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
