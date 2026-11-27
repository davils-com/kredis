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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val CHECK_VALUE: Int = 0x31C3
private const val FOO_SLOT: Int = 12_182
private const val BAR_SLOT: Int = 5_061
private const val MAX_LENGTH: Int = 64
private const val EMPTY_TAG: String = "foo{}{bar}"

class SlotsTest : FunSpec({
    context("the checksum") {
        test("is the CRC16 of XMODEM that Redis uses") {
            Slots.crc16("123456789".encodeToByteString()) shouldBe CHECK_VALUE
        }
    }

    context("the slot of a key") {
        test("is the checksum of the key modulo the number of slots") {
            Slots.of(Key.of("foo")) shouldBe FOO_SLOT
            Slots.of(Key.of("bar")) shouldBe BAR_SLOT
            Slots.of(Key.of("")) shouldBe 0
        }

        test("is the slot of its hash tag") {
            Slots.of(Key.of("{user1000}.following")) shouldBe Slots.of(Key.of("{user1000}.followers"))
            Slots.of(Key.of("foo{bar}{zap}")) shouldBe Slots.of(Key.of("bar"))
            Slots.of(Key.of("foo{{bar}}zap")) shouldBe Slots.of(Key.of("{bar"))
        }

        test("is the slot of the whole key when the hash tag is empty or not closed") {
            Slots.of(Key.of(EMPTY_TAG)) shouldBe Slots.of(EMPTY_TAG.encodeToByteString())
            Slots.of(Key.of(EMPTY_TAG)) shouldBe Slots.crc16(EMPTY_TAG.encodeToByteString()) % Slots.COUNT
            Slots.of(Key.of("foo{bar")) shouldBe Slots.crc16("foo{bar".encodeToByteString()) % Slots.COUNT
            Slots.of(Key.of("foo}bar{")) shouldBe Slots.crc16("foo}bar{".encodeToByteString()) % Slots.COUNT
        }

        test("is always a slot, whatever the bytes") {
            checkAll(Arb.byteArray(Arb.int(0..MAX_LENGTH), Arb.byte())) { bytes ->
                Slots.of(ByteString(bytes)) shouldBeInRange 0..<Slots.COUNT
            }
        }

        test("is the same for every key that shares a hash tag") {
            checkAll(genA = Arb.string(1..MAX_LENGTH), genB = Arb.string(0..MAX_LENGTH)) { tag, rest ->
                val clean = tag.filterNot { character -> character == '{' || character == '}' }.ifEmpty { "t" }
                Slots.of(Key.of("{$clean}$rest")) shouldBe Slots.of(Key.of(clean))
            }
        }
    }
})
