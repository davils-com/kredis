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

package com.davils.kredis.search.internal

import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Value
import com.davils.kredis.search.Limits
import com.davils.kredis.search.SortField
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.query.Query
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal val DIALECTS: IntRange = 1..4

private const val FIELD_MESSAGE: String =
    "must be 1 to ${Limits.MAX_FIELD_LENGTH} letters, digits and underscores"

private const val NAME_MESSAGE: String = "must be 1 to ${Limits.MAX_NAME_LENGTH} characters without blanks, " +
    "control characters or unpaired surrogates"

internal fun ValidationScope.checkName(property: KProperty<*>, text: String) {
    if (Words.isName(text)) return
    fail(property, NAME_MESSAGE, ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.checkField(property: KProperty<*>, name: String) {
    if (Words.isField(name)) return
    fail(property, FIELD_MESSAGE, ViolationCodes.INVALID_FIELD)
}

internal fun ValidationScope.checkFields(property: KProperty<*>, names: List<String>, isEmptyAllowed: Boolean = true) {
    val range = (0.takeIf { isEmptyAllowed } ?: 1)..Limits.MAX_FIELDS
    if (names.size !in range) {
        fail(property, "must name ${range.first} to ${range.last} fields", ViolationCodes.TOO_MANY)
        return
    }
    each(property, names) { name ->
        if (!Words.isField(name)) fail(FIELD_MESSAGE, ViolationCodes.INVALID_FIELD)
    }
}

internal fun ValidationScope.checkSortFields(property: KProperty<*>, fields: List<SortField>) {
    checkFields(property, fields.map(SortField::name), isEmptyAllowed = false)
}

internal fun ValidationScope.checkTerms(property: KProperty<*>, terms: List<String>) {
    if (terms.size !in 1..Limits.MAX_TERMS) {
        fail(property, "must hold 1 to ${Limits.MAX_TERMS} terms", ViolationCodes.TOO_MANY)
        return
    }
    each(property, terms) { term ->
        if (!Words.isTerm(term)) fail(TERM_MESSAGE, ViolationCodes.INVALID_TERM)
    }
}

internal fun ValidationScope.checkTerm(property: KProperty<*>, term: String) {
    if (Words.isTerm(term)) return
    fail(property, TERM_MESSAGE, ViolationCodes.INVALID_TERM)
}

internal fun ValidationScope.checkExpression(property: KProperty<*>, expression: String?) {
    val present = expression ?: return
    if (present.isNotBlank() && present.length <= Limits.MAX_EXPRESSION_LENGTH) return
    fail(property, "must hold 1 to ${Limits.MAX_EXPRESSION_LENGTH} characters", ViolationCodes.TOO_LONG)
}

internal fun ValidationScope.checkParameters(property: KProperty<*>, parameters: Map<String, Value>) {
    if (parameters.size > Limits.MAX_PARAMETERS) {
        fail(property, "must hold at most ${Limits.MAX_PARAMETERS} parameters", ViolationCodes.TOO_MANY)
        return
    }
    checkFields(property, parameters.keys.toList())
}

internal fun ValidationScope.checkDialect(property: KProperty<*>, dialect: Int) {
    if (dialect in DIALECTS) return
    fail(property, "must be between ${DIALECTS.first} and ${DIALECTS.last}", ViolationCodes.INVALID_DIALECT)
}

internal fun ValidationScope.checkDuration(property: KProperty<*>, duration: Duration?) {
    val present = duration ?: return
    if (present >= 1.milliseconds && present.isFinite()) return
    fail(property, "must be at least a millisecond and finite", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.checkCount(property: KProperty<*>, value: Long, minimum: Long) {
    if (value >= minimum) return
    fail(property, "must be at least $minimum", ViolationCodes.INVALID_NUMBER)
}

internal fun ValidationScope.checkQuery(property: KProperty<*>, query: Query) {
    val problems = QueryRules.problemsOf(query)
    problems.forEach { problem -> fail(property, problem.message, problem.code) }
    if (problems.isNotEmpty()) return
    val text = QueryText.render(query)
    if (text.length <= Limits.MAX_QUERY_LENGTH && text.isNotEmpty()) return
    fail(property, "must be 1 to ${Limits.MAX_QUERY_LENGTH} characters once escaped", ViolationCodes.TOO_LONG)
}

private const val TERM_MESSAGE: String =
    "must be 1 to ${Limits.MAX_TERM_LENGTH} characters without unpaired surrogates"
