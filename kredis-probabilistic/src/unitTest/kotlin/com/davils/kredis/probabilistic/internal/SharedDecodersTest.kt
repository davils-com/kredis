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

package com.davils.kredis.probabilistic.internal

import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.probabilistic.FilterChunk
import com.davils.kredis.probabilistic.fixture.bulk
import com.davils.kredis.probabilistic.fixture.decoded
import com.davils.kredis.probabilistic.fixture.list
import com.davils.kredis.probabilistic.fixture.number
import com.davils.kredis.probabilistic.fixture.rejectsAll
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val ITERATOR: Long = 7
private const val HIDDEN: String = "never-shown"

class SharedDecodersTest : FunSpec({
    context("a chunk of a dump") {
        test("is read with its data or as the empty end") {
            SharedDecoders.chunk.decode(list(number(ITERATOR), bulk("x"))) shouldBe
                decoded(FilterChunk(ITERATOR, "x".encodeToByteString()))
            SharedDecoders.chunk.decode(list(number(0), Reply.Nil)) shouldBe decoded(FilterChunk(0, ByteString()))
            FilterChunk(0, ByteString()).isLast shouldBe true
            FilterChunk(ITERATOR, ByteString()).isLast shouldBe false
        }

        test("is rejected when it is malformed") {
            SharedDecoders.chunk.rejectsAll(
                number(1),
                list(number(1)),
                list(bulk("1"), bulk("x")),
                list(number(1), number(1)),
                list(number(1), bulk("x"), bulk("y")),
            )
        }

        test("is a value that never shows its data") {
            val chunk = FilterChunk(ITERATOR, HIDDEN.encodeToByteString())

            chunk.toString() shouldNotContain HIDDEN
            chunk shouldBe FilterChunk(ITERATOR, HIDDEN.encodeToByteString())
            chunk shouldNotBe FilterChunk(0, HIDDEN.encodeToByteString())
            chunk shouldNotBe FilterChunk(ITERATOR, ByteString())
            chunk shouldNotBe Any()
            chunk.hashCode() shouldBe FilterChunk(ITERATOR, HIDDEN.encodeToByteString()).hashCode()
        }
    }

    context("dropped items") {
        test("are read with gaps") {
            SharedDecoders.nullableValues.decode(list(Reply.Nil, bulk("a"))) shouldBe
                decoded(listOf(null, Value.of("a")))
        }
    }

    context("the numbers of an info") {
        test("are read from integers, doubles and texts") {
            Scalars.longOf(number(1)) shouldBe 1L
            Scalars.longOf(bulk("2.0")) shouldBe 2L
            Scalars.longOf(bulk("x")) shouldBe null
            Scalars.fieldsOf(number(1)) shouldBe null
            Reading(number(1)).isComplete shouldBe false
        }
    }
})
