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

package com.davils.kredis.search

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.fixture.fake.RecordedCommand
import com.davils.kredis.search.fixture.INDEX
import com.davils.kredis.search.fixture.bulk
import com.davils.kredis.search.fixture.list
import com.davils.kredis.search.fixture.number
import com.davils.kredis.search.query.Query
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

private const val CURSOR: Long = 7
private const val READ: String = "READ"
private const val DELETE: String = "DEL"
private const val PAGES: Int = 3

private val ROW: Reply = list(number(1), list(bulk("a"), bulk("1")))

private fun page(cursor: Long): Reply = list(ROW, number(cursor))

private fun answer(command: RecordedCommand): Reply {
    val first = CURSOR.takeIf { command.name == "FT.AGGREGATE" }
    val cursor = first ?: 0L.takeIf { command.subcommand == READ }
    return cursor?.let(::page) ?: FakeCommands.OK
}

private fun pagingServer(): FakeCommands {
    var read = 0
    return FakeCommands { command ->
        read += 1
        val next = CURSOR.takeIf { read < PAGES } ?: 0L
        page(next).takeUnless { command.subcommand == DELETE } ?: FakeCommands.OK
    }
}

class CursorsTest : FunSpec({
    context("aggregate pages") {
        test("are read until the cursor is exhausted") {
            val fake = FakeCommands(::answer)

            val read = fake.aggregatePages(INDEX, Query.All) { cursor(1) }.toList()

            read.map { page -> page.getOrNull()?.cursor } shouldBe listOf(CURSOR, 0L)
            fake.commands.map { command -> command.subcommand } shouldBe listOf(null, READ)
        }

        test("delete the cursor when the collector stops early") {
            val fake = FakeCommands(::answer)

            val pages = fake.aggregatePages(INDEX, Query.All) { cursor(1) }

            pages.take(1).toList()

            fake.commands.map { command -> command.subcommand } shouldBe listOf(null, DELETE)
            fake.last?.arguments shouldBe listOf(INDEX, "7")
        }

        test("leave nothing behind when there is no cursor") {
            val fake = FakeCommands { ROW }

            val pages = fake.aggregatePages(INDEX, Query.All) {}

            pages.take(1).toList()

            fake.commands.size shouldBe 1
        }

        test("stop after a failure of the first page") {
            val fake = FakeCommands { Reply.Status("OK") }

            val read = fake.aggregatePages(INDEX, Query.All) { cursor(1) }.toList()

            read.single().shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
            fake.commands.size shouldBe 1
        }

        test("delete the cursor when a later page fails") {
            val fake = FakeCommands { command ->
                page(CURSOR).takeIf { command.name == "FT.AGGREGATE" } ?: Reply.Error("ERR cursor")
            }

            val read = fake.aggregatePages(INDEX, Query.All) { cursor(1) }.toList()

            read.last().isFailure shouldBe true
            fake.commands.map { command -> command.subcommand } shouldBe listOf(null, READ, DELETE)
        }

        test("end with a protocol failure and delete the cursor past their page limit") {
            val endless = FakeCommands { command ->
                page(CURSOR).takeUnless { command.subcommand == DELETE } ?: FakeCommands.OK
            }

            val read = endless.aggregatePages(INDEX, Query.All, maxPages = PAGES) { cursor(1) }.toList()

            read.size shouldBe PAGES + 1
            read.last() shouldBe Outcome.Failure(ClientFailure.Protocol())
            endless.commands.map { command -> command.subcommand } shouldBe
                listOf(null) + List(PAGES - 1) { READ } + DELETE
        }

        test("read every page at their page limit") {
            val fake = pagingServer()

            val pages = fake.aggregatePages(INDEX, Query.All, maxPages = PAGES) { cursor(1) }.toList()

            pages.map { page -> page.getOrNull()?.cursor } shouldBe List(PAGES - 1) { CURSOR } + 0L
        }

        test("send nothing for invalid input") {
            val fake = FakeCommands(::answer)

            val read = fake.aggregatePages(" ", Query.All) { cursor(1) }.toList()

            read.single().shouldBeInstanceOf<Outcome.Failure<ClientFailure.Invalid>>()
            fake.commands shouldBe emptyList()
        }
    }
})
