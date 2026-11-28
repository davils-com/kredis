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

package com.davils.kredis.commands.scan

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.commands.Pattern
import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.VALUE_Y
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.Y
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.decimal
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.commands.sortedset.Scored
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.fixture.fake.RecordedCommand
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

private const val NEXT: String = "7"
private const val SCORE: Double = 1.0
private const val SCAN: String = "SCAN"
private const val MATCH: String = "MATCH"
private const val COUNT: String = "COUNT"
private const val TWO: String = "2"
private const val TYPE: String = "TYPE"
private const val EMPTY_PAGES: Int = 3

private val types: Map<ScanType, String> = mapOf(
    ScanType.String to "string",
    ScanType.List to "list",
    ScanType.Set to "set",
    ScanType.SortedSet to "zset",
    ScanType.Hash to "hash",
    ScanType.Stream to "stream",
)

private fun paging(first: Reply, last: Reply): FakeCommands = FakeCommands { command ->
    first.takeIf { cursorOf(command) == ZERO } ?: last
}

private fun cursorOf(command: RecordedCommand): String =
    command.arguments.firstOrNull { argument -> argument.all(Char::isDigit) }.orEmpty()

private suspend fun <T> onlyOf(flow: Flow<T>): T {
    val items = flow.toList()
    return items.single()
}

private fun page(cursor: String, vararg items: Reply): Reply = elements(bulk(cursor), elements(*items))

class ScansTest : FunSpec({
    context("scanning keys") {
        test("follows the cursor until the server returns to the start") {
            val fake = paging(first = page(NEXT, bulk(A)), last = page(ZERO, bulk(B)))

            val flow = Scans.keys(commands = fake, pattern = Pattern.glob("*"), count = 2, type = ScanType.Hash)
            val keys = flow.toList()

            keys shouldBe listOf(success(KEY_A), success(KEY_B))
            fake.commands.first().words shouldBe listOf(SCAN, ZERO, MATCH, "*", COUNT, TWO, TYPE, "hash")
            fake.commands.last().words shouldBe listOf(SCAN, NEXT, MATCH, "*", COUNT, TWO, TYPE, "hash")
        }

        test("names every type") {
            types.forEach { (type, name) ->
                val fake = FakeCommands { page(ZERO) }
                Scans.keys(fake, type = type).toList()
                fake.commands.single().words shouldBe listOf(SCAN, ZERO, TYPE, name)
            }
        }

        test("stops after a failure") {
            val fake = FakeCommands { integer(1) }

            val results = Scans.keys(fake).toList()

            results.single().shouldBeInstanceOf<Outcome.Failure<*>>()
            fake.commands.single().words shouldBe listOf(SCAN, ZERO)
        }

        test("stops when the collector stops") {
            val fake = FakeCommands { page(NEXT, bulk(A)) }

            val keys = Scans.keys(fake).take(2)

            keys.toList() shouldBe listOf(success(KEY_A), success(KEY_A))
            fake.commands.size shouldBe 2
        }

        test("ends a walk of endless empty pages with a protocol failure, even under a collector that stops") {
            val fake = FakeCommands { page(NEXT) }

            val walk = Scans.keys(fake, maxEmptyPages = EMPTY_PAGES)
            val results = walk.take(1).toList()

            results.single() shouldBe Outcome.Failure(ClientFailure.Protocol())
            fake.commands.size shouldBe EMPTY_PAGES
            val endless = Scans.keys(FakeCommands { page(NEXT) }).toList()
            endless.single() shouldBe Outcome.Failure(ClientFailure.Protocol())
        }

        test("allows empty pages in a row below the limit and counts them again after an element") {
            val replies = ArrayDeque(
                listOf(page(NEXT), page(NEXT), page(NEXT, bulk(X)), page(NEXT), page(NEXT), page(ZERO)),
            )
            val fake = FakeCommands { replies.removeFirst() }

            Scans.set(fake, KEY_A, maxEmptyPages = EMPTY_PAGES).toList() shouldBe listOf(success(VALUE_X))
            fake.commands.size shouldBe EMPTY_PAGES * 2
        }

        test("refuses a limit of empty pages below one") {
            shouldThrow<IllegalArgumentException> { Scans.keys(FakeCommands(), maxEmptyPages = 0) }
            Scans.hash(FakeCommands { page(ZERO) }, KEY_A, maxEmptyPages = 1).toList() shouldBe emptyList()
            Scans.sortedSet(FakeCommands { page(ZERO) }, KEY_A, maxEmptyPages = 1).toList() shouldBe emptyList()
        }

        test("refuses pages without a cursor") {
            val replies = listOf(
                elements(integer(1), elements()),
                elements(bulk(ZERO)),
                bulk(ZERO),
                page(ZERO, integer(1)),
            )

            replies.forEach { reply ->
                onlyOf(Scans.keys(FakeCommands { reply })).shouldBeInstanceOf<Outcome.Failure<*>>()
            }
        }
    }

    context("scanning collections") {
        test("scans hashes, sets and sorted sets") {
            val hash = FakeCommands { page(ZERO, bulk(X), bulk(Y)) }
            val set = FakeCommands { page(ZERO, bulk(X)) }
            val sorted = FakeCommands { page(ZERO, bulk(X), decimal(SCORE)) }

            Scans.hash(hash, KEY_A).toList() shouldBe listOf(success(VALUE_X to VALUE_Y))
            Scans.set(set, KEY_A, pattern = Pattern.prefix(X)).toList() shouldBe listOf(success(VALUE_X))
            Scans.sortedSet(sorted, KEY_A, count = 1).toList() shouldBe listOf(success(Scored(VALUE_X, SCORE)))
            hash.commands.single().words shouldBe listOf("HSCAN", A, ZERO)
            set.commands.single().words shouldBe listOf("SSCAN", A, ZERO, MATCH, "x*")
            sorted.commands.single().words shouldBe listOf("ZSCAN", A, ZERO, COUNT, "1")
        }

        test("keeps every pair of a hash in order") {
            val hash = FakeCommands { page(ZERO, bulk(X), bulk(Y), bulk(X), bulk(X)) }

            Scans.hash(hash, KEY_A).toList() shouldBe listOf(success(VALUE_X to VALUE_Y), success(VALUE_X to VALUE_X))
        }

        test("refuses pairs of the wrong shape") {
            val replies = listOf(page(ZERO, bulk(X)), page(ZERO, integer(1), bulk(X)), page(ZERO, bulk(X), integer(1)))

            replies.forEach { reply ->
                onlyOf(Scans.hash(FakeCommands { reply }, KEY_A)).shouldBeInstanceOf<Outcome.Failure<*>>()
            }
        }

        test("ends empty collections at once") {
            Scans.set(FakeCommands { page(ZERO) }, KEY_A).toList() shouldBe emptyList()
            Scans.sortedSet(FakeCommands { page(ZERO) }, KEY_A).toList() shouldBe emptyList()
        }
    }
})
