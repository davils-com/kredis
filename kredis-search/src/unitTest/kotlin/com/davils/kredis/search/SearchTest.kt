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

import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.fixture.INDEX
import com.davils.kredis.search.fixture.built
import com.davils.kredis.search.fixture.codes
import com.davils.kredis.search.fixture.wordsOf
import com.davils.kredis.search.index.SearchField
import com.davils.kredis.search.query.Query
import com.davils.kredis.search.query.SearchOptionsBuilder
import com.davils.kredis.search.query.term
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.checkAll
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val LIMIT: String = "LIMIT"
private const val DIALECT: String = "DIALECT"
private const val SEARCH: String = "FT.SEARCH"
private const val CURSOR_COMMAND: String = "FT.CURSOR"
private const val SCHEMA: String = "SCHEMA"
private const val DROP: String = "FT.DROPINDEX"
private const val ALIAS: String = "a"
private const val HIDDEN: String = "never-shown"
private const val CURSOR: Long = 7
private const val TWENTY: Long = 20
private const val TOO_HIGH_DIALECT: Int = 5
private const val TOO_FAR: Int = 5

private val ALL: Query = Query.All

private val SPELL_OPTIONS: List<String> = listOf("distance", "terms", "fullscoreinfo", "Distance")

class SearchTest : FunSpec({
    context("searching") {
        test("sends the default options") {
            wordsOf(Search.query(INDEX, term("x"))) shouldBe listOf(SEARCH, INDEX, "x", LIMIT, "0", "10", DIALECT, "2")
        }

        test("sends every option") {
            val command = Search.query(INDEX, ALL) {
                offset = 1
                count = TWENTY
                isWithContent = false
                isWithScores = true
                timeout = 1.seconds
                dialect = 3
                returning("a", "b")
                sortBy("a", isAscending = false)
                parameter("p", Value.of("v"))
            }

            wordsOf(command) shouldBe listOf(
                SEARCH, INDEX, "*", "NOCONTENT", "WITHSCORES", "RETURN", "2", "a", "b", "SORTBY", "a", "DESC",
                "TIMEOUT", "1000", LIMIT, "1", "20", "PARAMS", "2", "p", "v", DIALECT, "3",
            )
            command.built().safety shouldBe Safety.ReadOnly
        }

        test("refuses impossible options at once") {
            val outcome = Search.query(" ", ALL) {
                offset = -1
                count = -1
                dialect = TOO_HIGH_DIALECT
                timeout = Duration.ZERO
                returning("a b")
                sortBy("a-b")
                parameter("p q", Value.of("v"))
            }

            outcome.codes() shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_NAME,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_NUMBER,
                ViolationCodes.INVALID_DIALECT,
                ViolationCodes.INVALID_DURATION,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_FIELD,
                ViolationCodes.INVALID_FIELD,
            )
            Search.query(INDEX, ALL) { dialect = 0 }.codes() shouldBe listOf(ViolationCodes.INVALID_DIALECT)
            Search.query(INDEX, ALL) { timeout = Duration.INFINITE }.codes() shouldBe
                listOf(ViolationCodes.INVALID_DURATION)
        }

        test("checks the fields and parameters at the limit and one past it") {
            val most = Search.query(INDEX, ALL) {
                repeat(Limits.MAX_FIELDS) { returning("f") }
                repeat(Limits.MAX_PARAMETERS) { index -> parameter("p$index", Value.of("v")) }
            }
            val tooMany = Search.query(INDEX, ALL) {
                repeat(Limits.MAX_FIELDS + 1) { returning("f") }
                repeat(Limits.MAX_PARAMETERS + 1) { index -> parameter("p$index", Value.of("v")) }
            }

            most.isSuccess shouldBe true
            tooMany.codes() shouldBe listOf(ViolationCodes.TOO_MANY, ViolationCodes.TOO_MANY)
        }

        test("keeps a parameter one argument whatever its value") {
            val command = Search.query(INDEX, Query.Raw("@title:\$p")) { parameter("p", Value.of("x | @a:{*}")) }

            wordsOf(command) shouldBe listOf(
                SEARCH, INDEX, "@title:\$p", LIMIT, "0", "10", "PARAMS", "2", "p", "x | @a:{*}", DIALECT, "2",
            )
        }

        test("describes its options without the query") {
            val options = SearchOptionsBuilder(INDEX, term(HIDDEN)).build()

            options.toString() shouldBe "SearchOptions(offset=0, count=10, dialect=2)"
            options.toString() shouldNotContain HIDDEN
            options.parameters shouldBe emptyMap()
        }

        test("is frozen once it is built") {
            val builder = SearchOptionsBuilder(INDEX, ALL)
            builder.build()

            shouldThrow<IllegalStateException> { builder.count = 1 }
            shouldThrow<IllegalStateException> { builder.returning("a") }
        }
    }

    context("the other commands") {
        test("send their arguments in order") {
            mapOf(
                Search.alter(
                    INDEX,
                    SearchField.Numeric("n"),
                ) to listOf("FT.ALTER", INDEX, SCHEMA, "ADD", "n", "NUMERIC"),
                Search.drop(INDEX) to listOf(DROP, INDEX),
                Search.drop(INDEX, isDeletingDocuments = true) to listOf(DROP, INDEX, "DD"),
                Search.info(INDEX) to listOf("FT.INFO", INDEX),
                Search.readCursor(INDEX, CURSOR) to listOf(CURSOR_COMMAND, "READ", INDEX, "7"),
                Search.deleteCursor(INDEX, CURSOR) to listOf(CURSOR_COMMAND, "DEL", INDEX, "7"),
                Search.addAlias(alias = ALIAS, index = INDEX) to listOf("FT.ALIASADD", ALIAS, INDEX),
                Search.updateAlias(alias = ALIAS, index = INDEX) to listOf("FT.ALIASUPDATE", ALIAS, INDEX),
                Search.deleteAlias(ALIAS) to listOf("FT.ALIASDEL", ALIAS),
                Search.tagValues(index = INDEX, field = "t") to listOf("FT.TAGVALS", INDEX, "t"),
                Search.explain(INDEX, term("x")) to listOf("FT.EXPLAIN", INDEX, "x", DIALECT, "2"),
                Search.spellcheck(INDEX, term("x")) to listOf("FT.SPELLCHECK", INDEX, "x", "DISTANCE", "1"),
            ).forEach { (outcome, words) -> wordsOf(outcome) shouldBe words }
            wordsOf(Search.indexes()) shouldBe listOf("FT._LIST")
        }

        test("declare that reading a cursor moves it") {
            Search.readCursor(INDEX, CURSOR).built().safety shouldBe Safety.Unsafe
            Search.deleteCursor(INDEX, CURSOR).built().safety shouldBe Safety.Idempotent
        }

        test("refuse invalid names, fields and distances") {
            Search.drop("a b").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.info("").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.readCursor("\u0000", CURSOR).codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.deleteCursor("a\nb", CURSOR).codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.addAlias(alias = " ", index = INDEX).codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.updateAlias(alias = ALIAS, index = "").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.deleteAlias("").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
            Search.tagValues(index = INDEX, field = "t:x").codes() shouldBe listOf(ViolationCodes.INVALID_FIELD)
            Search.alter(INDEX, SearchField.Numeric(" ")).codes() shouldBe listOf(ViolationCodes.INVALID_FIELD)
            Search.explain(INDEX, term(""), dialect = 0).codes() shouldBe
                listOf(ViolationCodes.INVALID_QUERY, ViolationCodes.INVALID_DIALECT)
            Search.spellcheck(INDEX, term("x"), distance = 0).codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            val tooFar = Search.spellcheck(INDEX, term("x"), distance = TOO_FAR)
            tooFar.codes() shouldBe listOf(ViolationCodes.INVALID_NUMBER)
            Search.spellcheck(INDEX, term("x"), distance = Limits.MAX_SPELL_DISTANCE).isSuccess shouldBe true
        }

        test("refuse an index or a query that the spell check would read as its option") {
            checkAll(Arb.element(SPELL_OPTIONS), Arb.boolean()) { option, isUpper ->
                val written = option.uppercase().takeIf { isUpper } ?: option
                Search.spellcheck(INDEX, term(written)).codes() shouldBe listOf(ViolationCodes.RESERVED_WORD)
                Search.spellcheck(written, term("x")).codes() shouldBe listOf(ViolationCodes.RESERVED_WORD)
                Search.explain(INDEX, term(written)).isSuccess shouldBe true
            }
            wordsOf(Search.spellcheck(INDEX, term("distances"))) shouldBe
                listOf("FT.SPELLCHECK", INDEX, "distances", "DISTANCE", "1")
            Search.spellcheck(INDEX, Query.Raw("Terms")).codes() shouldBe listOf(ViolationCodes.RESERVED_WORD)
        }

        test("check names at the limit and one past it") {
            val longest = "n".repeat(Limits.MAX_NAME_LENGTH)

            Search.info(longest).isSuccess shouldBe true
            Search.info(longest + "n").codes() shouldBe listOf(ViolationCodes.INVALID_NAME)
        }

        test("sort fields are values") {
            SortField("a") shouldBe SortField("a")
            SortField("a") shouldNotBe SortField("a", isAscending = false)
            SortField("a") shouldNotBe SortField("b")
            SortField("a") shouldNotBe Any()
            SortField("a").hashCode() shouldBe SortField("a").hashCode()
            SortField("a").toString() shouldBe "SortField(name=a, isAscending=true)"
        }
    }
})
