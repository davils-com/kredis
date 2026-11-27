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

import com.davils.kredis.commands.fixture.connected
import com.davils.kredis.commands.fixture.protocols
import com.davils.kredis.commands.fixture.unique
import com.davils.kredis.commands.fixture.value
import com.davils.kredis.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val KEY: String = "bitmap"
private const val BYTE_BITS: Int = 8
private const val SECOND_BYTE: Long = 8
private const val LAST_BIT: Long = 15
private const val MISSING_BIT: Long = -1
private const val COUNTER_MAX: Long = 255
private const val COUNTER_START: Long = 250
private const val STEP: Long = 10
private const val WRAPPED: Long = 4
private const val SIGNED_MIN: Long = -128
private const val SIGNED_STEP: Long = -1
private const val SIGNED_MAX: Long = 127
private const val THIRD_BIT: Long = 2

private val UNSIGNED_BYTE: BitFieldType = BitFieldType(BYTE_BITS)
private val SIGNED_BYTE: BitFieldType = BitFieldType(BYTE_BITS, isSigned = true)

class BitmapsIntegrationTest : FunSpec({
    context("bitmaps and BITFIELD").config(enabledIf = { Docker.isAvailable }) {
        protocols.forEach { protocol ->
            test("sets, reads, counts and finds bits over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    client.execute(Bitmaps.set(key, offset = 1, isSet = true)).value() shouldBe false
                    client.execute(Bitmaps.set(key, offset = 1, isSet = true)).value() shouldBe true
                    client.execute(Bitmaps.set(key, offset = LAST_BIT, isSet = true)).value() shouldBe false
                    client.execute(Bitmaps.get(key, offset = 1)).value() shouldBe true
                    client.execute(Bitmaps.get(key, offset = 0)).value() shouldBe false
                    client.execute(Bitmaps.count(key)).value() shouldBe 2L
                    client.execute(Bitmaps.count(key, BitRange(start = 1, end = 1))).value() shouldBe 1L
                    val inBits = BitRange(start = 0, end = SECOND_BYTE, isInBits = true)
                    client.execute(Bitmaps.count(key, inBits)).value() shouldBe 1L
                    client.execute(Bitmaps.position(key, isSet = true)).value() shouldBe 1L
                    client.execute(Bitmaps.position(key, isSet = false)).value() shouldBe 0L
                    val second = BitRange(start = 1, end = 1)
                    client.execute(Bitmaps.position(key, isSet = true, range = second)).value() shouldBe LAST_BIT
                    client.execute(Bitmaps.position(unique(KEY), isSet = true)).value() shouldBe MISSING_BIT
                }
            }

            test("combines bitmaps with operations over $protocol") {
                connected(protocol) { client ->
                    val first = unique(KEY)
                    val second = unique(KEY)
                    val target = unique(KEY)
                    client.execute(Bitmaps.set(first, offset = 0, isSet = true)).value()
                    client.execute(Bitmaps.set(first, offset = 1, isSet = true)).value()
                    client.execute(Bitmaps.set(second, offset = 1, isSet = true)).value()
                    client.execute(Bitmaps.set(second, offset = THIRD_BIT, isSet = true)).value()
                    val both = listOf(first, second)
                    client.execute(Bitmaps.operate(BitOperation.And, target, both)).value() shouldBe 1L
                    client.execute(Bitmaps.count(target)).value() shouldBe 1L
                    client.execute(Bitmaps.operate(BitOperation.Or, target, both)).value() shouldBe 1L
                    client.execute(Bitmaps.count(target)).value() shouldBe THIRD_BIT + 1
                    client.execute(Bitmaps.operate(BitOperation.Xor, target, both)).value()
                    client.execute(Bitmaps.count(target)).value() shouldBe 2L
                    client.execute(Bitmaps.operate(BitOperation.Not, target, listOf(first))).value()
                    client.execute(Bitmaps.count(target)).value() shouldBe (BYTE_BITS - 2).toLong()
                }
            }

            test("reads, writes and counts fields with overflow control over $protocol") {
                connected(protocol) { client ->
                    val key = unique(KEY)
                    val written = listOf(
                        BitFieldOperation.Set(UNSIGNED_BYTE, offset = 0, value = COUNTER_START),
                        BitFieldOperation.Get(UNSIGNED_BYTE, offset = 0),
                        BitFieldOperation.Increment(UNSIGNED_BYTE, offset = 0, by = STEP),
                        BitFieldOperation.Overflow(BitFieldOverflow.Saturate),
                        BitFieldOperation.Increment(UNSIGNED_BYTE, offset = 0, by = COUNTER_MAX),
                        BitFieldOperation.Overflow(BitFieldOverflow.Fail),
                        BitFieldOperation.Increment(UNSIGNED_BYTE, offset = 0, by = 1),
                    )
                    client.execute(Bitmaps.field(key, written)).value() shouldBe
                        listOf(0L, COUNTER_START, WRAPPED, COUNTER_MAX, null)
                    val signed = listOf(
                        BitFieldOperation.Set(SIGNED_BYTE, offset = SECOND_BYTE, value = SIGNED_MIN),
                        BitFieldOperation.Increment(SIGNED_BYTE, offset = SECOND_BYTE, by = SIGNED_STEP),
                    )
                    client.execute(Bitmaps.field(key, signed)).value() shouldBe listOf(0L, SIGNED_MAX)
                    client.execute(Bitmaps.field(key, emptyList())).value() shouldBe emptyList()
                }
            }
        }
    }
})
