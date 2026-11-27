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

package com.davils.kredis.pubsub

import com.davils.kredis.core.Limits
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val GLOB: Char = '*'

class KeyspaceTest : FunSpec({
    context("keyspace channels") {
        test("name the notifications of keys and events") {
            Keyspace.keys(0) shouldBe "__keyspace@0__:*"
            Keyspace.keys(1, "user:*") shouldBe "__keyspace@1__:user:*"
            Keyspace.events(1, "expired") shouldBe "__keyevent@1__:expired"
            Keyspace.events(Limits.MAX_DATABASE) shouldBe "__keyevent@${Limits.MAX_DATABASE}__:*"
        }

        test("refuse a database out of its range") {
            shouldThrow<IllegalArgumentException> { Keyspace.keys(-1) }
            shouldThrow<IllegalArgumentException> { Keyspace.events(Limits.MAX_DATABASE + 1) }
        }
    }

    context("literal text") {
        test("escapes every special character of a glob") {
            Keyspace.literal("""a*b?c[d]e\f""") shouldBe """a\*b\?c\[d\]e\\f"""
            Keyspace.literal("plain:key") shouldBe "plain:key"
            Keyspace.keys(0, Keyspace.literal("user:*")) shouldBe """__keyspace@0__:user:\*"""
        }

        test("leaves no special character of a glob unescaped") {
            checkAll(Arb.string()) { text ->
                val escaped = Keyspace.literal(text)
                unescaped(escaped).none { character -> character == GLOB } shouldBe true
                unescapedText(escaped) shouldBe text
            }
        }
    }
})

private fun unescaped(escaped: String): List<Char> {
    val found = mutableListOf<Char>()
    var isEscaped = false
    escaped.forEach { character ->
        if (!isEscaped && character != '\\') found += character
        isEscaped = !isEscaped && character == '\\'
    }
    return found
}

private fun unescapedText(escaped: String): String = buildString {
    var isEscaped = false
    escaped.forEach { character ->
        val isMarker = !isEscaped && character == '\\'
        if (!isMarker) append(character)
        isEscaped = isMarker
    }
}
