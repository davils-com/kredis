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

import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoders
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString

private const val SECRET: String = "never-shown"

class CommandTest : FunSpec({
    context("a command") {
        test("travels as its name, its subcommand and its arguments") {
            val command = command(
                name = "CLIENT",
                decoder = Decoders.text,
                safety = Safety.ReadOnly,
                subcommand = "LIST",
            ) {
                key(Key.of("k"))
                keys(listOf(Key.of("l")))
                value(Value.of("v"))
                values(listOf(Value.of("w")))
                value(1L, Codecs.long)
                bytes("b".encodeToByteString())
                token("EX")
                number(2L)
                number(Double.NEGATIVE_INFINITY)
            }
            command.words.map { word -> word.decodeToString() } shouldBe
                listOf("CLIENT", "LIST", "k", "l", "v", "w", "1", "b", "EX", "2", "-inf")
            command.keys shouldBe listOf(Key.of("k"), Key.of("l"))
            command.label shouldBe "CLIENT LIST"
            command.safety shouldBe Safety.ReadOnly
        }

        test("refuses NaN, which Redis cannot read") {
            shouldThrow<IllegalArgumentException> { command("INCRBYFLOAT", Decoders.text) { number(Double.NaN) } }
        }

        test("can be decoded in another way") {
            val command = command("GET", Decoders.text, Safety.ReadOnly) { key(Key.of("k")) }
            val bytes = command.decodedBy(Decoders.bytes)
            bytes.words shouldBe command.words
            bytes.safety shouldBe Safety.ReadOnly
        }

        test("never shows its arguments") {
            val command = command("SET", Decoders.ok) {
                key(Key.of(SECRET))
                value(Value.of(SECRET))
            }
            command.toString() shouldNotContain SECRET
            command.arguments.forEach { argument -> argument.toString() shouldNotContain SECRET }
            Key.of(SECRET).toString() shouldNotContain SECRET
            Value.of(SECRET).toString() shouldNotContain SECRET
            BlockingCommand(command, timeout = null).toString() shouldNotContain SECRET
        }
    }

    context("keys and values") {
        test("decode their bytes") {
            Key.of("k").text shouldBe "k"
            Value.of(2L, Codecs.long).decode(Codecs.long) shouldBe DecodeResult.Decoded(2L)
            Argument.KeyArgument(Key.of("a")) shouldBe Argument.KeyArgument(Key.of("a"))
            val plain = Argument.Plain("a".encodeToByteString())
            plain.hashCode() shouldBe Argument.Plain("a".encodeToByteString()).hashCode()
            val pop = command("BLPOP", Decoders.unit)
            BlockingCommand(pop, timeout = null) shouldBe BlockingCommand(pop, timeout = null)
            BlockingCommand(pop, timeout = null).hashCode() shouldBe BlockingCommand(pop, timeout = null).hashCode()
        }
    }
})
