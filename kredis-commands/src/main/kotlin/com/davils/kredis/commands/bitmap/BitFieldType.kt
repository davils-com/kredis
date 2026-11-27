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
 * The type of a field of `BITFIELD`: an integer of [bits] bits, signed or not. Redis accepts 1 to 64 bits for a
 * signed field and 1 to 63 for an unsigned one and refuses any other width.
 *
 * @property bits the width in bits.
 * @property isSigned whether the integer is signed.
 * @since 1.0.0
 */
public class BitFieldType(public val bits: Int, public val isSigned: Boolean = false) {
    internal val token: String get() = (SIGNED.takeIf { isSigned } ?: UNSIGNED) + bits

    override fun equals(other: Any?): Boolean =
        other is BitFieldType && other.bits == bits && other.isSigned == isSigned

    override fun hashCode(): Int = bits * HASH_FACTOR + isSigned.hashCode()

    override fun toString(): String = token

    private companion object {
        private const val SIGNED: String = "i"
        private const val UNSIGNED: String = "u"
        private const val HASH_FACTOR: Int = 31
    }
}
