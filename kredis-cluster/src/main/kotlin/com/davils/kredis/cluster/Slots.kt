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

package com.davils.kredis.cluster

import com.davils.kredis.core.command.Key
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.indexOf

/**
 * The hash slots of Redis Cluster: a key belongs to the slot of the CRC16 of its bytes, or of its hash tag, the bytes
 * between the first `{` and the next `}` when they are not empty. Keys that share a hash tag share a slot, so one
 * command, a transaction or an exclusive scope can span them. The computation is pure and safe from many threads.
 *
 * @since 1.0.0
 */
public object Slots {
    /**
     * The number of hash slots, 16384.
     *
     * @since 1.0.0
     */
    public const val COUNT: Int = 16_384

    private const val POLYNOMIAL: Int = 0x1021
    private const val HIGH_BIT: Int = 0x8000
    private const val WORD: Int = 0xFFFF
    private const val BYTE: Int = 0xFF
    private const val BITS: Int = 8
    private const val OPEN: Byte = '{'.code.toByte()
    private const val CLOSE: Byte = '}'.code.toByte()

    /**
     * The slot of [key].
     *
     * @param key the key; any bytes, an empty key included.
     * @return the slot, from 0 to [COUNT] minus 1.
     * @since 1.0.0
     */
    public fun of(key: Key): Int = of(key.bytes)

    /**
     * The slot of the bytes of a key.
     *
     * @param bytes the bytes of the key.
     * @return the slot, from 0 to [COUNT] minus 1.
     * @since 1.0.0
     */
    public fun of(bytes: ByteString): Int = crc16(hashed(bytes)) and COUNT - 1

    internal fun crc16(bytes: ByteString): Int {
        var crc = 0
        for (index in 0 until bytes.size) {
            crc = crc xor (bytes[index].toInt() and BYTE shl BITS)
            repeat(BITS) { crc = step(crc) }
        }
        return crc
    }

    private fun step(crc: Int): Int {
        val shifted = crc shl 1 and WORD
        if (crc and HIGH_BIT == 0) return shifted
        return shifted xor POLYNOMIAL
    }

    private fun hashed(key: ByteString): ByteString {
        val open = key.indexOf(OPEN)
        val close = key.indexOf(CLOSE, startIndex = open + 1).takeIf { open >= 0 } ?: -1
        if (close <= open + 1) return key
        return key.substring(startIndex = open + 1, endIndex = close)
    }
}
