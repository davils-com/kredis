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

package com.davils.kredis.serialization.json

import com.davils.kredis.serialization.Limits
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.filter
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val PREFIX: String = "$['"
private const val SUFFIX: String = "']"
private const val BACKSLASH: Char = '\\'
private val ROOT: JsonPath = JsonPath.ROOT

private fun nameOf(expression: String): String? {
    val quoted = expression.removePrefix(PREFIX).removeSuffix(SUFFIX)
    val isWrapped = expression.startsWith(PREFIX) && expression.endsWith(SUFFIX)
    val name = StringBuilder()
    var isEscaped = false
    var isClosed = false
    quoted.forEach { character ->
        val isEscape = !isEscaped && character == BACKSLASH
        val isQuote = !isEscaped && character == '\''
        isClosed = isClosed || isQuote
        if (!isEscape) name.append(character)
        isEscaped = isEscape
    }
    return name.toString().takeIf { isWrapped && !isClosed && !isEscaped }
}

class JsonPathTest : FunSpec({
    context("a member built from input") {
        test("cannot leave its quotes or add a selector") {
            mapOf(
                """*""" to """$['*']""",
                """..""" to """$['..']""",
                """']""" to """$['\']']""",
                """'""" to """$['\'']""",
                """"""" to """$['"']""",
                """\""" to """$['\\']""",
                """\'""" to """$['\\\'']""",
                """a']['b""" to """$['a\'][\'b']""",
                """a'].*..b[?(@)]""" to """$['a\'].*..b[?(@)]']""",
            ).forEach { (name, expected) -> ROOT.child(name).expression shouldBe expected }
            val nested = ROOT.child("a")
            nested.child("b").expression shouldBe "$['a']['b']"
        }

        test("always reads back as that one name") {
            checkAll(Arb.string().filter { name -> name.none(Char::isISOControl) }) { name ->
                nameOf(ROOT.child(name).expression) shouldBe name
            }
        }

        test("is refused with control characters or past the longest path") {
            ROOT.childOrNull("a\nb") shouldBe null
            ROOT.childOrNull("x".repeat(Limits.MAX_PATH_LENGTH)) shouldBe null
            val longest = "x".repeat(Limits.MAX_PATH_LENGTH - PREFIX.length - SUFFIX.length)
            ROOT.childOrNull(longest).shouldNotBeNull()
            shouldThrow<IllegalArgumentException> { ROOT.child("\u001b") }
        }
    }

    context("an element built from input") {
        test("is written as its number") {
            val items = ROOT.child("items")
            items.index(0).expression shouldBe "$['items'][0]"
            ROOT.index(-1).expression shouldBe "$[-1]"
            checkAll(Arb.long()) { position -> ROOT.index(position).expression shouldBe "$[$position]" }
        }

        test("is refused past the longest path") {
            val long = JsonPath.parse("$" + ".a".repeat((Limits.MAX_PATH_LENGTH - 1) / 2))
            long.indexOrNull(0) shouldBe null
            shouldThrow<IllegalArgumentException> { long.index(0) }
        }
    }
})
