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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the search commands report when their input is invalid; such a command is never
 * built and its failure is a `ClientFailure.Invalid`.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of an index, an alias, a dictionary, a synonym group or a language is blank, longer than
     * [Limits.MAX_NAME_LENGTH], or holds a blank, a control character or an unpaired surrogate.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kredis.search.invalid-name")

    /**
     * The name of a field, an alias of a field or a parameter is not 1 to [Limits.MAX_FIELD_LENGTH] letters, digits
     * and underscores, so it could change the structure of a query; or the path of a field is blank or too long.
     *
     * @since 1.0.0
     */
    public val INVALID_FIELD: ViolationCode = ViolationCode("kredis.search.invalid-field")

    /**
     * A part of a query cannot be expressed: an empty term, phrase, prefix or tag list, a fuzzy distance out of range,
     * NaN in a range, or text with an unpaired surrogate.
     *
     * @since 1.0.0
     */
    public val INVALID_QUERY: ViolationCode = ViolationCode("kredis.search.invalid-query")

    /**
     * A schema names no field.
     *
     * @since 1.0.0
     */
    public val MISSING_FIELDS: ViolationCode = ViolationCode("kredis.search.missing-fields")

    /**
     * A number is out of its range, such as a negative offset, a count below 1, a weight that is not positive or a
     * score that is NaN.
     *
     * @since 1.0.0
     */
    public val INVALID_NUMBER: ViolationCode = ViolationCode("kredis.search.invalid-number")

    /**
     * A dialect is not between 1 and 4.
     *
     * @since 1.0.0
     */
    public val INVALID_DIALECT: ViolationCode = ViolationCode("kredis.search.invalid-dialect")

    /**
     * A timeout or an idle time is not positive or not finite.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kredis.search.invalid-duration")

    /**
     * A vector field has fewer than 1 or more than [Limits.MAX_DIMENSIONS] dimensions.
     *
     * @since 1.0.0
     */
    public val INVALID_DIMENSIONS: ViolationCode = ViolationCode("kredis.search.invalid-dimensions")

    /**
     * The separator of a tag field is a blank, a control character or not a single character of the basic plane.
     *
     * @since 1.0.0
     */
    public val INVALID_SEPARATOR: ViolationCode = ViolationCode("kredis.search.invalid-separator")

    /**
     * A term of a dictionary, a synonym group or a suggestion is empty, too long or holds an unpaired surrogate.
     *
     * @since 1.0.0
     */
    public val INVALID_TERM: ViolationCode = ViolationCode("kredis.search.invalid-term")

    /**
     * A list is empty where it must not be, or longer than its limit in [Limits].
     *
     * @since 1.0.0
     */
    public val TOO_MANY: ViolationCode = ViolationCode("kredis.search.too-many")

    /**
     * A query, an expression or a path is longer than its limit in [Limits], or a query nests deeper than
     * [Limits.MAX_QUERY_DEPTH].
     *
     * @since 1.0.0
     */
    public val TOO_LONG: ViolationCode = ViolationCode("kredis.search.too-long")

    /**
     * A term, a query or a name is a keyword the server would read as an option in its place, such as
     * `SKIPINITIALSCAN` as the first term of `FT.SYNUPDATE` or `DISTANCE` as the query of `FT.SPELLCHECK`.
     *
     * @since 1.0.0
     */
    public val RESERVED_WORD: ViolationCode = ViolationCode("kredis.search.reserved-word")
}
