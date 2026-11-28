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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.serialization.Limits
import com.davils.kredis.serialization.decodeLimits
import com.davils.kredis.serialization.fixture.Point
import com.davils.kredis.serialization.fixture.bulk
import com.davils.kredis.serialization.fixture.elements
import com.davils.kredis.serialization.fixture.integer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.serialization.builtins.serializer

private const val TEN: Long = 10
private const val SECOND: Long = 2
private const val SET_WORDS: Int = 4
private const val SPENT: Double = 1.5
private val CRLF: String = charArrayOf('\r', '\n').concatToString()
private const val HALF: Double = 0.5
private const val POINT: String = """{"x":1,"y":2}"""

private val KEY: Key = Key.of("k")
private val OTHER: Key = Key.of("o")
private val PATH: JsonPath = JsonPath.parse("$.a")

private suspend fun wordsOf(command: Command<*>): List<String> {
    val fake = FakeCommands { integer(1) }
    fake.execute(command)
    return fake.last?.words.orEmpty()
}

private suspend fun <R> answered(command: Command<R>, reply: Reply): Outcome<R, ClientFailure> =
    FakeCommands { reply }.execute(command)

class JsonDocumentsTest : FunSpec({
    val json = JsonDocuments()

    context("writing documents") {
        test("encodes values through their serializer as one argument each") {
            wordsOf(json.set(KEY, Point(x = 1, y = 2))) shouldBe listOf("JSON.SET", "k", "$", POINT)
            val conditional = json.set(
                key = KEY,
                value = Point(x = 1, y = 2),
                path = PATH,
                condition = JsonCondition.IfAbsent,
            )
            wordsOf(conditional) shouldBe
                listOf("JSON.SET", "k", "$.a", POINT, "NX")
            wordsOf(json.setMany(mapOf(KEY to 1, OTHER to 2), Int.serializer())) shouldBe
                listOf("JSON.MSET", "k", "$", "1", "o", "$", "2")
            wordsOf(
                json.merge(key = KEY, value = Point(x = 1, y = 2), serializer = Point.serializer(), path = PATH),
            ) shouldBe listOf("JSON.MERGE", "k", "$.a", POINT)
            val plain = json.set(KEY, Point(x = 1, y = 2))
            plain.safety shouldBe Safety.Idempotent
            val present = json.set(key = KEY, value = 1, path = PATH, condition = JsonCondition.IfPresent)
            present.safety shouldBe Safety.Unsafe
        }

        test("keeps a value that holds commands inside its own argument") {
            val hostile = "x" + CRLF + "FLUSHALL" + CRLF
            val words = wordsOf(json.set(KEY, hostile))
            words.size shouldBe SET_WORDS
            words.last() shouldBe """"x\r\nFLUSHALL\r\n""""
        }
    }

    context("the retry safety of deleting and trimming") {
        test("lets a deletion by names alone be retried and no other") {
            listOf(
                "$",
                "$.a.b",
                "$..a",
                "$.a.*",
                "$['a']['b']",
                """$["a"]""",
                """$['a\']']""",
            ).forEach { path -> json.delete(KEY, JsonPath.parse(path)).safety shouldBe Safety.Idempotent }
            listOf(
                "$.items[0]",
                "$.items[-1]",
                "$.items[0:2]",
                "$.items[*]",
                "$.items[?(@.x>1)]",
                "$['a','b']",
                "$[ 'a']",
                "$['a'0]",
                "$['a",
                "$[",
            ).forEach { path -> json.delete(KEY, JsonPath.parse(path)).safety shouldBe Safety.Unsafe }
        }

        test("classify every path built from names and positions") {
            checkAll(Arb.string(), Arb.long()) { name, position ->
                val member = JsonPath.ROOT.childOrNull(name) ?: JsonPath.ROOT
                json.delete(KEY, member).safety shouldBe Safety.Idempotent
                json.delete(KEY, member.index(position)).safety shouldBe Safety.Unsafe
            }
        }

        test("lets a trim be retried only when trimming again removes nothing more") {
            listOf(0L to -1L, 0L to 0L, 0L to TEN, -TEN to -1L).forEach { (start, stop) ->
                json.trimArray(key = KEY, path = PATH, start = start, stop = stop).safety shouldBe Safety.Idempotent
            }
            val unsafe = listOf(1L to -1L, 0L to -SECOND, SECOND to TEN, -TEN to -SECOND, -1L to TEN, 1L to 0L)
            unsafe.forEach { (start, stop) ->
                json.trimArray(key = KEY, path = PATH, start = start, stop = stop).safety shouldBe Safety.Unsafe
            }
        }
    }

    context("reading documents") {
        test("decodes the matches of a path") {
            answered(json.get<Point>(KEY), bulk("[$POINT]")) shouldBe Outcome.Success(listOf(Point(x = 1, y = 2)))
            answered(json.get<Point>(KEY), Reply.Nil) shouldBe Outcome.Success(emptyList())
            answered(json.get<Point>(KEY), bulk("[{")).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
            answered(json.get<Point>(KEY), integer(1)).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
            answered(
                json.getMany(listOf(KEY, OTHER), Point.serializer(), PATH),
                elements(bulk("[$POINT]"), Reply.Nil),
            ) shouldBe
                Outcome.Success(listOf(listOf(Point(x = 1, y = 2)), null))
            wordsOf(json.getMany(listOf(KEY), Point.serializer())) shouldBe listOf("JSON.MGET", "k", "$")
        }

        test("refuses replies past its limits") {
            val strict = JsonDocuments(limits = decodeLimits { maxDepth = 1 })
            answered(
                strict.get<List<Int>>(KEY),
                bulk("[[1]]"),
            ).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
        }

        test("reads types, numbers, flags and keys") {
            answered(json.type(KEY), elements(bulk("object"), elements(bulk("integer")))) shouldBe
                Outcome.Success(listOf(JsonType.Object, JsonType.Integer))
            answered(
                json.type(KEY),
                elements(bulk("unknown")),
            ).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
            answered(json.type(KEY), integer(1)).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
            answered(json.type(KEY), elements(integer(1))).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
            wordsOf(json.get(KEY, Int.serializer())) shouldBe listOf("JSON.GET", "k", "$")
            wordsOf(json.clear(KEY)) shouldBe listOf("JSON.CLEAR", "k", "$")
            answered(json.increment(KEY, PATH, HALF), elements(integer(1), Reply.Decimal(HALF), Reply.Nil)) shouldBe
                Outcome.Success(listOf(1.0, HALF, null))
            answered(json.increment(KEY, PATH, HALF), bulk("[1.5,null]")) shouldBe Outcome.Success(listOf(SPENT, null))
            answered(
                json.increment(KEY, PATH, HALF),
                elements(bulk("x")),
            ).shouldBeInstanceOf<Outcome.Failure<ClientFailure.Decode>>()
            answered(json.toggle(KEY, PATH), elements(integer(1), integer(0), Reply.Nil)) shouldBe
                Outcome.Success(listOf(true, false, null))
            answered(json.objectKeys(KEY, PATH), elements(elements(bulk("a")), Reply.Nil)) shouldBe
                Outcome.Success(listOf(listOf("a"), null))
            answered(json.set(KEY, 1), Reply.Nil) shouldBe Outcome.Success(false)
            answered(json.set(KEY, 1), Reply.Status("OK")) shouldBe Outcome.Success(true)
            answered(json.popFromArray(KEY, PATH, Int.serializer()), elements(bulk("1"), Reply.Nil)) shouldBe
                Outcome.Success(listOf(1, null))
        }
    }

    context("changing values") {
        test("sends the arguments in the order of the command") {
            val numbers = listOf(1, 2)
            val appended = json.appendToArray(key = KEY, path = PATH, values = numbers, serializer = Int.serializer())
            mapOf(
                json.delete(KEY) to listOf("JSON.DEL", "k", "$"),
                json.clear(KEY, PATH) to listOf("JSON.CLEAR", "k", "$.a"),
                json.toggle(KEY, PATH) to listOf("JSON.TOGGLE", "k", "$.a"),
                json.increment(KEY, PATH, HALF) to listOf("JSON.NUMINCRBY", "k", "$.a", "0.5"),
                json.appendToString(KEY, PATH, "x") to listOf("JSON.STRAPPEND", "k", "$.a", "\"x\""),
                json.stringLength(KEY, PATH) to listOf("JSON.STRLEN", "k", "$.a"),
                appended to listOf("JSON.ARRAPPEND", "k", "$.a", "1", "2"),
                json.insertIntoArray(
                    key = KEY,
                    path = PATH,
                    index = 0,
                    values = listOf(1),
                    serializer = Int.serializer(),
                ) to
                    listOf("JSON.ARRINSERT", "k", "$.a", "0", "1"),
                json.indexInArray(
                    key = KEY,
                    path = PATH,
                    value = 1,
                    serializer = Int.serializer(),
                ) to listOf("JSON.ARRINDEX", "k", "$.a", "1"),
                json.arrayLength(KEY, PATH) to listOf("JSON.ARRLEN", "k", "$.a"),
                json.popFromArray(KEY, PATH, Int.serializer()) to listOf("JSON.ARRPOP", "k", "$.a", "-1"),
                json.trimArray(
                    key = KEY,
                    path = PATH,
                    start = 0,
                    stop = TEN,
                ) to listOf("JSON.ARRTRIM", "k", "$.a", "0", "10"),
                json.objectKeys(KEY, PATH) to listOf("JSON.OBJKEYS", "k", "$.a"),
                json.objectLength(KEY, PATH) to listOf("JSON.OBJLEN", "k", "$.a"),
            ).forEach { (command, words) -> wordsOf(command) shouldBe words }
            shouldThrow<IllegalArgumentException> { json.increment(KEY, PATH, Double.NaN) }
            json.toString() shouldBe "JsonDocuments(DecodeLimits(maxBytes=16777216, maxDepth=64))"
        }
    }

    context("paths") {
        test("start at the root, fit their limit and hold no control characters") {
            JsonPath.ROOT.expression shouldBe "$"
            JsonPath.parse("$..price").toString() shouldBe "$..price"
            JsonPath.parseOrNull("a") shouldBe null
            JsonPath.parseOrNull("$\na") shouldBe null
            JsonPath.parseOrNull("$" + "a".repeat(Limits.MAX_PATH_LENGTH)) shouldBe null
            val longest = JsonPath.parseOrNull("$" + "a".repeat(Limits.MAX_PATH_LENGTH - 1))
            longest?.run { expression.length } shouldBe Limits.MAX_PATH_LENGTH
            shouldThrow<IllegalArgumentException> { JsonPath.parse("x") }
        }
    }
})
