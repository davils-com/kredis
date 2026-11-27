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
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.core.Client
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import com.davils.kredis.search.aggregate.AggregationBuilder
import com.davils.kredis.search.aggregate.count
import com.davils.kredis.search.aggregate.sum
import com.davils.kredis.search.index.SearchField
import com.davils.kredis.search.index.SearchTarget
import com.davils.kredis.search.query.Query
import com.davils.kredis.search.query.between
import com.davils.kredis.search.query.field
import com.davils.kredis.search.query.prefix
import com.davils.kredis.search.query.raw
import com.davils.kredis.search.query.tagged
import com.davils.kredis.search.query.term
import com.davils.kredis.search.result.AggregatePage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

private const val TITLE: String = "title"
private const val NUMBER: String = "n"
private const val TAG: String = "tag"
private const val HELLO: String = "hello"
private const val HELLO_WORLD: String = "hello world"
private const val HELP: String = "help"
private const val WORLD: String = "world"
private const val ALPHA: String = "alpha"
private const val BETA: String = "beta"
private const val THIRD: Int = 3
private const val RED: String = "red"
private const val TOTAL: String = "total"
private const val HOSTILE: String = "a | b @x:{y}"
private const val DOCUMENTS: Int = 5
private const val PAGE: Long = 2
private const val PAGES: Int = 3
private const val LOW: Double = 2.0
private const val HIGH: Double = 3.0

private val PROTOCOLS: List<Protocol> = listOf(Protocol.Resp3, Protocol.Resp2)
private val names = generateSequence(1) { index -> index + 1 }.iterator()

private fun unique(prefix: String): String = "$prefix${names.next()}x${System.nanoTime()}"

private fun document(prefix: String, number: Int): String = "$prefix$number"

private fun prefixOf(index: String): String = "$index:"

private fun <T> Outcome<T, ClientFailure>.value(): T = shouldBeInstanceOf<Outcome.Success<T>>().value

private suspend fun <R> Client.run(command: Command<R>): R = execute(command).value()

private suspend fun <R> Client.run(outcome: Outcome<Command<R>, ClientFailure>): R = attempt(outcome).value()

private suspend fun <R> Client.attempt(outcome: Outcome<Command<R>, ClientFailure>): Outcome<R, ClientFailure> =
    outcome.flatMap { command -> execute(command) }

private fun hash(key: String, vararg fields: Pair<String, String>): Command<Long> = command("HSET", Decoders.integer) {
    key(Key.of(key))
    fields.forEach { (name, value) ->
        token(name)
        token(value)
    }
}

private fun json(key: String, document: String): Command<Unit> = command("JSON.SET", Decoders.ok) {
    key(Key.of(key))
    token("$")
    token(document)
}

private suspend fun connected(protocol: Protocol, block: suspend (Client) -> Unit) = coroutineScope {
    val owner = CoroutineScope(coroutineContext + Job())
    val client = TestClients.plain(owner, Servers.plain, database = 0) { this.protocol = protocol }
    try {
        block(client)
    } finally {
        client.close()
        owner.cancel()
    }
}

private suspend fun Client.indexed(index: String, prefix: String) {
    run(
        Search.create(index) {
            prefix(prefix)
            field(SearchField.Text(TITLE, isSortable = true))
            field(SearchField.Numeric(NUMBER, isSortable = true))
            field(SearchField.Tag(TAG))
        },
    )
}

private suspend fun Client.stored(prefix: String, number: Int, title: String, tag: String) {
    run(hash(document(prefix, number), TITLE to title, NUMBER to "$number", TAG to tag))
}

private fun Client.pages(index: String, configure: AggregationBuilder.() -> Unit) =
    aggregatePages(index, Query.All, configure)

class SearchIntegrationTest : FunSpec({
    context("the server").config(enabledIf = { Docker.isAvailable }) {
        test("loads the search and the JSON documents of Redis") {
            val modules = Servers.plain.cli("MODULE", "LIST")

            modules shouldContain "search"
            modules shouldContain "ReJSON"
        }
    }

    context("an index").config(enabledIf = { Docker.isAvailable }) {
        PROTOCOLS.forEach { protocol ->
            test("finds hashes with every option over $protocol") {
                connected(protocol) { client ->
                    val index = unique("books")
                    val prefix = prefixOf(index)
                    client.indexed(index, prefix)
                    client.stored(prefix = prefix, number = 1, title = HELLO_WORLD, tag = RED)
                    client.stored(prefix = prefix, number = 2, title = "hello there", tag = "blue")
                    client.stored(prefix = prefix, number = 3, title = "goodbye", tag = RED)

                    val found = client.run(
                        Search.query(index, term(HELLO)) {
                            isWithScores = true
                            returning(TITLE)
                            sortBy(NUMBER, isAscending = false)
                            count = 1
                        },
                    )
                    val best = found.documents.single()
                    val range = client.run(
                        Search.query(index, field(NUMBER, between(from = LOW, to = HIGH))) { isWithContent = false },
                    )

                    found.total shouldBe 2L
                    best.id shouldBe document(prefix, 2)
                    best.fields shouldBe mapOf(TITLE to "hello there")
                    best.score shouldNotBe null
                    range.documents.map { found -> found.id } shouldContainExactlyInAnyOrder
                        listOf(document(prefix, 2), document(prefix, THIRD))
                    client.run(Search.query(index, field(TAG, tagged(RED)))).total shouldBe 2L
                    client.run(Search.query(index, prefix("good"))).total shouldBe 1L
                    client.run(Search.tagValues(index = index, field = TAG)) shouldContainExactlyInAnyOrder
                        listOf(RED, "blue")
                    val info = client.run(Search.info(index))
                    info.name shouldBe index
                    info.documents shouldBe PAGES.toLong()
                    client.run(Search.alter(index, SearchField.Numeric("pages")))
                    client.run(Search.explain(index, term(HELLO))) shouldContain HELLO
                    client.run(Search.indexes()) shouldContain index
                    client.run(Search.drop(index, isDeletingDocuments = true))
                    client.run(Search.indexes()).contains(index) shouldBe false
                }
            }

            test("finds JSON documents over $protocol") {
                connected(protocol) { client ->
                    val index = unique("documents")
                    val prefix = prefixOf(index)
                    val other = """{"title":"other","n":2}"""
                    client.run(
                        Search.create(index) {
                            target = SearchTarget.Json
                            prefix(prefix)
                            field(SearchField.Text(path = "$.title", alias = TITLE))
                            field(SearchField.Numeric(path = "$.n", alias = NUMBER))
                        },
                    )
                    client.run(json(key = document(prefix, 1), document = """{"title":"hello json","n":1}"""))
                    client.run(json(key = document(prefix, 2), document = other))

                    val found = client.run(Search.query(index, term("json")) { returning(TITLE) })
                    val whole = client.run(Search.query(index, field(NUMBER, between(from = LOW, to = LOW))))

                    found.total shouldBe 1L
                    found.documents.single().fields shouldBe mapOf(TITLE to "hello json")
                    whole.documents.single().fields["$"] shouldBe other
                    client.run(Search.drop(index, isDeletingDocuments = true))
                }
            }

            test("aggregates in pages through a cursor over $protocol") {
                connected(protocol) { client ->
                    val index = unique("rows")
                    val prefix = prefixOf(index)
                    client.indexed(index, prefix)
                    for (number in 1..DOCUMENTS) {
                        client.stored(
                            prefix = prefix,
                            number = number,
                            title = "row",
                            tag = "t${number % 2}",
                        )
                    }

                    val outcomes = client.pages(index) {
                        load(NUMBER)
                        cursor(PAGE)
                    }
                    val pages: List<AggregatePage> = outcomes.toList().map { page -> page.value() }
                    val rows = pages.flatMap { page -> page.rows }
                    val early = client.pages(index) { cursor(PAGE) }
                    val head = early.take(1).toList()
                    val first = head.single().value()
                    val read = client.attempt(Search.readCursor(index, first.cursor))
                    val groups = client.run(
                        Search.aggregate(index, Query.All) {
                            groupBy(TAG, reducers = listOf(count(TOTAL), sum(NUMBER, alias = "sum")))
                        },
                    )

                    pages.size shouldBe PAGES
                    rows.map { row -> row[NUMBER] } shouldContainExactlyInAnyOrder (1..DOCUMENTS).map(Int::toString)
                    pages.last().isLast shouldBe true
                    first.isLast shouldBe false
                    read.shouldBeInstanceOf<Outcome.Failure<ClientFailure.Server>>()
                    groups.rows.associate { row -> row[TAG] to row[TOTAL] } shouldBe mapOf("t0" to "2", "t1" to "3")
                    client.run(Search.drop(index, isDeletingDocuments = true))
                }
            }

            test("corrects, completes and expands words over $protocol") {
                connected(protocol) { client ->
                    val index = unique("words")
                    val prefix = prefixOf(index)
                    val alias = unique("alias")
                    val suggestions = Key.of(unique("suggestions"))
                    val dictionary = unique("dictionary")
                    client.indexed(index, prefix)
                    client.stored(prefix = prefix, number = 1, title = HELLO_WORLD, tag = RED)

                    val corrections = client.run(Search.spellcheck(index, term("helo")))
                    corrections["helo"].orEmpty().map { correction -> correction.suggestion } shouldContain HELLO
                    client.run(Synonyms.update(index = index, group = "g1", terms = listOf(HELLO, "hi")))
                    client.run(Synonyms.dump(index)) shouldBe mapOf(HELLO to listOf("g1"), "hi" to listOf("g1"))
                    client.run(Dictionaries.add(dictionary, listOf(ALPHA, BETA))) shouldBe 2L
                    client.run(Dictionaries.dump(dictionary)) shouldContainExactlyInAnyOrder listOf(ALPHA, BETA)
                    client.run(Dictionaries.delete(dictionary, listOf(ALPHA))) shouldBe 1L

                    client.run(Suggestions.add(suggestions, HELLO, 1.0)) shouldBe 1L
                    client.run(
                        Suggestions.add(key = suggestions, text = HELP, score = 1.0, isIncrement = true),
                    ) shouldBe 2L
                    val scored = client.run(Suggestions.get(suggestions, "hel", isWithScores = true))
                    val fuzzy = client.run(Suggestions.get(suggestions, "helo", isFuzzy = true))
                    scored.map { suggestion -> suggestion.text } shouldContainExactlyInAnyOrder listOf(HELLO, HELP)
                    scored.all { suggestion -> suggestion.score != null } shouldBe true
                    fuzzy.map { suggestion -> suggestion.text } shouldContain HELLO
                    client.run(Suggestions.delete(suggestions, HELP)) shouldBe true
                    client.run(Suggestions.count(suggestions)) shouldBe 1L

                    client.run(Search.addAlias(alias = alias, index = index))
                    client.run(Search.query(alias, term(WORLD))).total shouldBe 1L
                    client.run(Search.updateAlias(alias = alias, index = index))
                    client.run(Search.deleteAlias(alias))
                    val gone = client.attempt(Search.query(alias, term(WORLD)))
                    gone.shouldBeInstanceOf<Outcome.Failure<ClientFailure.Server>>()
                    client.run(Search.drop(index, isDeletingDocuments = true))
                }
            }

            test("matches hostile text literally over $protocol") {
                connected(protocol) { client ->
                    val index = unique("hostile")
                    val prefix = prefixOf(index)
                    client.indexed(index, prefix)
                    client.stored(prefix = prefix, number = 1, title = HELLO, tag = "a")
                    client.stored(prefix = prefix, number = 2, title = WORLD, tag = "b")
                    client.stored(prefix = prefix, number = 3, title = "other", tag = HOSTILE)

                    val literal = client.run(Search.query(index, field(TAG, tagged(HOSTILE))))

                    literal.documents.map { found -> found.id } shouldBe listOf(document(prefix, THIRD))
                    client.run(Search.query(index, raw("@$TAG:{a | b}"))).total shouldBe 2L
                    client.run(Search.query(index, term("hello | world"))).total shouldBe 0L
                    client.run(Search.query(index, raw("hello | world"))).total shouldBe 2L
                    client.run(Search.query(index, term("*"))).total shouldBe 0L
                    client.run(Search.drop(index, isDeletingDocuments = true))
                }
            }
        }
    }
})
