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

package com.davils.kredis.core.endpoint

import com.davils.konnect.core.port.Port
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val LONG_LABEL: Int = 64
private const val LABELS: Int = 127
private val ALLOWED: Set<Char> = ('a'..'z').toSet() + ('0'..'9').toSet() + setOf('-', '_', '.')

class HostTest : FunSpec({
    context("a host") {
        test("is an IP address or a host name in lower case") {
            Host.parse("127.0.0.1").shouldBeInstanceOf<Host.Literal>().authority shouldBe "127.0.0.1"
            Host.parse("::1").shouldBeInstanceOf<Host.Literal>().authority shouldBe "[::1]"
            Host.parse("Redis_1.Example.com").shouldBeInstanceOf<Host.Named>().value shouldBe "redis_1.example.com"
        }

        test("refuses everything else") {
            val long = listOf("a".repeat(LONG_LABEL), "${"a.".repeat(LABELS)}aa")
            val odd = listOf("", "a b", "-a", "a-", "a..b", "a\nb", "a:6379", "a~b", "a/b", "a{b")
            (long + odd).forEach { text -> Host.parseOrNull(text) shouldBe null }
            shouldThrow<IllegalArgumentException> { Host.parse("a b") }
        }

        test("of any text is a literal or a name of only letters, digits, hyphens, underscores and dots") {
            checkAll(Arb.string(0..LONG_LABEL)) { text ->
                val name = (Host.parseOrNull(text) as? Host.Named)?.value.orEmpty()
                name.all { character -> character in ALLOWED } shouldBe true
            }
        }
    }

    context("an address") {
        test("shows its host and port") {
            ServerAddress(Host.parse("::1"), Port(1)).toString() shouldBe "[::1]:1"
            ServerAddress(Host.parse("a")) shouldBe ServerAddress(Host.parse("a"), ServerAddress.DEFAULT_PORT)
            ServerAddress(Host.parse("a")).hashCode() shouldBe ServerAddress(Host.parse("a")).hashCode()
        }
    }
})
