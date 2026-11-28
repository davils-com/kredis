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

import com.davils.kredis.commands.fixture.HIDDEN
import com.davils.kredis.commands.fixture.SECRET_KEY
import com.davils.kredis.commands.fixture.shouldDifferFrom
import com.davils.kredis.commands.fixture.shouldEqualOnly
import com.davils.kredis.core.command.Key
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.ascii
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString

private const val ESCAPE: Byte = '\\'.code.toByte()
private const val MAX_PARTS: Int = 32
private const val MAX_LENGTH: Int = 64
private const val HOSTILE: String = """a*b?[c]\d"""
private const val ESCAPED: String = """a\*b\?\[c\]\\d"""
private const val STAR: String = "*"

private const val SPECIAL: String = """*?[]\"""
private const val BACKSLASH: String = """\"""

private val specialBytes: ByteArray = SPECIAL.encodeToByteString().toByteArray()
private val special: Set<Byte> = specialBytes.toSet()

private val symbols: List<String> = listOf("*", "?", "[", "]", BACKSLASH, "^", "-", "a")

private val parts: Arb<List<String>> = Arb.list(Arb.element(symbols), 0..MAX_PARTS)

private val adversarial: Arb<String> = parts.map { found -> found.joinToString("") }

private fun unescaped(bytes: ByteString): List<Byte>? {
    val literal = mutableListOf<Byte>()
    var index = 0
    while (index < bytes.size) {
        val byte = bytes[index]
        val isEscape = byte == ESCAPE && index + 1 < bytes.size
        if (!isEscape && byte in special) return null
        if (isEscape) index++
        literal += bytes[index]
        index++
    }
    return literal
}

private fun literalOf(text: String): List<Byte>? = unescaped(Pattern.literal(text).bytes)

class PatternTest : FunSpec({
    context("a literal pattern") {
        test("escapes every special character of a glob") {
            Pattern.literal(HOSTILE).bytes.decodeToString() shouldBe ESCAPED
            Pattern.literal(Key.of(HOSTILE)).bytes.decodeToString() shouldBe ESCAPED
        }

        test("matches nothing but its input for adversarial input") {
            checkAll(adversarial) { text ->
                val bytes = text.encodeToByteString().toByteArray()
                literalOf(text) shouldBe bytes.toList()
            }
        }

        test("matches nothing but its input for any text") {
            checkAll(Arb.string(0..MAX_LENGTH, Codepoint.ascii())) { text ->
                val bytes = text.encodeToByteString().toByteArray()
                literalOf(text).orEmpty() shouldContainExactly bytes.toList()
            }
        }
    }

    context("a prefix pattern") {
        test("escapes the prefix and matches anything after it") {
            Pattern.prefix(HOSTILE).bytes.decodeToString() shouldBe ESCAPED + STAR
            Pattern.prefix(Key.of(HOSTILE)).bytes.decodeToString() shouldBe ESCAPED + STAR
        }
    }

    context("a glob") {
        test("keeps its text as it is") {
            Pattern.glob(HOSTILE).bytes.decodeToString() shouldBe HOSTILE
            Pattern.ALL.bytes.decodeToString() shouldBe STAR
        }
    }

    context("equality") {
        test("compares the bytes and never shows them") {
            Pattern.literal(SECRET_KEY) shouldEqualOnly Pattern.glob(HIDDEN)
            Pattern.literal(SECRET_KEY) shouldDifferFrom listOf(Pattern.prefix(HIDDEN))
            Pattern.prefix(HIDDEN).toString() shouldNotContain HIDDEN
        }
    }
})
