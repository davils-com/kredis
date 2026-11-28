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

/**
 * The limits every input of the search commands is checked against before a command is built; nothing is truncated
 * silently.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The longest name of an index, an alias, a dictionary, a synonym group or a language, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_NAME_LENGTH: Int = 256

    /**
     * The longest name of a field, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_FIELD_LENGTH: Int = 256

    /**
     * The longest path of a field of a schema, such as a JSON path, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_PATH_LENGTH: Int = 1_024

    /**
     * The most fields of a schema, and the most fields one option or step names.
     *
     * @since 1.0.0
     */
    public const val MAX_FIELDS: Int = 1_024

    /**
     * The most prefixes of an index.
     *
     * @since 1.0.0
     */
    public const val MAX_PREFIXES: Int = 1_024

    /**
     * The most parts of a query, every term, phrase, range and combination counted.
     *
     * @since 1.0.0
     */
    public const val MAX_QUERY_PARTS: Int = 4_096

    /**
     * The deepest nesting of the parts of a query.
     *
     * @since 1.0.0
     */
    public const val MAX_QUERY_DEPTH: Int = 64

    /**
     * The longest text of a query, in characters, after escaping.
     *
     * @since 1.0.0
     */
    public const val MAX_QUERY_LENGTH: Int = 65_536

    /**
     * The longest expression of a filter of an index or of a step of an aggregation, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_EXPRESSION_LENGTH: Int = 16_384

    /**
     * The most steps of an aggregation, and the most reducers of one group.
     *
     * @since 1.0.0
     */
    public const val MAX_STEPS: Int = 1_024

    /**
     * The most parameters of a query.
     *
     * @since 1.0.0
     */
    public const val MAX_PARAMETERS: Int = 1_024

    /**
     * The most terms one dictionary or synonym command carries.
     *
     * @since 1.0.0
     */
    public const val MAX_TERMS: Int = 10_000

    /**
     * The longest term of a dictionary, a synonym group or a suggestion, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_TERM_LENGTH: Int = 1_024

    /**
     * The most dimensions of a vector field.
     *
     * @since 1.0.0
     */
    public const val MAX_DIMENSIONS: Int = 32_768

    /**
     * The largest distance of a fuzzy term.
     *
     * @since 1.0.0
     */
    public const val MAX_FUZZY_DISTANCE: Int = 3

    /**
     * The largest distance of a spelling correction.
     *
     * @since 1.0.0
     */
    public const val MAX_SPELL_DISTANCE: Int = 4

    /**
     * The most suggestions one `FT.SUGGET` returns.
     *
     * @since 1.0.0
     */
    public const val MAX_SUGGESTIONS: Long = 1_000

    /**
     * The most pages `aggregatePages` reads through one cursor before it ends with a `ClientFailure.Protocol`.
     *
     * @since 1.0.0
     */
    public const val MAX_CURSOR_PAGES: Int = 1_000_000
}
