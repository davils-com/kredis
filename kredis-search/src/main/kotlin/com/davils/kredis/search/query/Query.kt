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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.search.query

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * A query of the search of Redis as a tree. A query is checked and turned into text when a command is built from it:
 * every word, prefix and tag is escaped, so that no input can add an operator, a field or a group to the query, and
 * every field name must be letters, digits and underscores. A query that fails these checks, nests deeper than
 * `Limits.MAX_QUERY_DEPTH`, has more than `Limits.MAX_QUERY_PARTS` parts or is longer than `Limits.MAX_QUERY_LENGTH`
 * once escaped is refused and no command is built. Its `toString` never shows a word.
 *
 * @since 1.0.0
 */
public sealed class Query {
    internal abstract val identity: List<Any?>

    final override fun equals(other: Any?): Boolean =
        other is Query && other.javaClass == javaClass && other.identity == identity

    final override fun hashCode(): Int = identity.hashCode()

    final override fun toString(): String = "Query.${javaClass.simpleName}"

    /**
     * Every document, `*`.
     *
     * @since 1.0.0
     */
    public object All : Query() {
        override val identity: List<Any?> get() = emptyList()
    }

    /**
     * A word, escaped; it must not be empty.
     *
     * @property word the word.
     * @since 1.0.0
     */
    public class Term(public val word: String) : Query() {
        override val identity: List<Any?> get() = listOf(word)
    }

    /**
     * Words in this order, each escaped; there must be at least one and none may be empty.
     *
     * @param words the words.
     * @since 1.0.0
     */
    public class Phrase(words: List<String>) : Query() {
        /**
         * The words.
         *
         * @since 1.0.0
         */
        public val words: List<String> = words.immutableList()

        override val identity: List<Any?> get() = words
    }

    /**
     * Words that start with a prefix, escaped; the prefix must not be empty, because an empty prefix would match
     * every document.
     *
     * @property start the prefix.
     * @since 1.0.0
     */
    public class Prefix(public val start: String) : Query() {
        override val identity: List<Any?> get() = listOf(start)
    }

    /**
     * Words within a distance of edits of a word, escaped.
     *
     * @property word the word; it must not be empty.
     * @property distance the most edits, from 1 to `Limits.MAX_FUZZY_DISTANCE`.
     * @since 1.0.0
     */
    public class Fuzzy(public val word: String, public val distance: Int) : Query() {
        override val identity: List<Any?> get() = listOf(word, distance)
    }

    /**
     * Numbers within a range of a numeric field; neither bound may be NaN.
     *
     * @property from the lower bound, or `null` for no lower bound.
     * @property to the upper bound, or `null` for no upper bound.
     * @property isInclusive whether the bounds themselves match.
     * @since 1.0.0
     */
    public class Range(public val from: Double?, public val to: Double?, public val isInclusive: Boolean = true) :
        Query() {
        override val identity: List<Any?> get() = listOf(from, to, isInclusive)
    }

    /**
     * Any of the values of a tag field, each escaped; there must be at least one and none may be empty.
     *
     * @param values the values.
     * @since 1.0.0
     */
    public class Tags(values: List<String>) : Query() {
        /**
         * The values.
         *
         * @since 1.0.0
         */
        public val values: List<String> = values.immutableList()

        override val identity: List<Any?> get() = values
    }

    /**
     * A query within one field.
     *
     * @property field the name of the field, 1 to `Limits.MAX_FIELD_LENGTH` letters, digits and underscores.
     * @property query the query.
     * @since 1.0.0
     */
    public class InField(public val field: String, public val query: Query) : Query() {
        override val identity: List<Any?> get() = listOf(this.field, query)
    }

    /**
     * Every part matches.
     *
     * @param parts the parts.
     * @since 1.0.0
     */
    public class And(parts: List<Query>) : Query() {
        /**
         * The parts.
         *
         * @since 1.0.0
         */
        public val queries: List<Query> = parts.immutableList()

        override val identity: List<Any?> get() = queries
    }

    /**
     * Any part matches.
     *
     * @param parts the parts.
     * @since 1.0.0
     */
    public class Or(parts: List<Query>) : Query() {
        /**
         * The parts.
         *
         * @since 1.0.0
         */
        public val queries: List<Query> = parts.immutableList()

        override val identity: List<Any?> get() = queries
    }

    /**
     * The query does not match.
     *
     * @property query the query.
     * @since 1.0.0
     */
    public class Not(public val query: Query) : Query() {
        override val identity: List<Any?> get() = listOf(query)
    }

    /**
     * A query in the syntax of the search, sent as it is. It is not escaped or checked beyond its length, so it must
     * never be built from input; pass input through the parameters of the search and refer to them as `$name`.
     *
     * @property expression the query.
     * @since 1.0.0
     */
    public class Raw(public val expression: String) : Query() {
        override val identity: List<Any?> get() = listOf(expression)
    }
}
