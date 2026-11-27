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
import com.davils.kredis.search.Limits
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.index.SearchField

internal fun ValidationScope.checkSchemaField(field: SearchField) {
    val path = field.path
    val isPath = path.isNotBlank() && path.length <= Limits.MAX_PATH_LENGTH && Words.isWellFormed(path)
    if (!isPath) fail(SearchField::path, PATH_MESSAGE, ViolationCodes.INVALID_FIELD)
    field.alias?.let { alias -> checkField(SearchField::alias, alias) }
    specific(field)
}

private const val PATH_MESSAGE: String = "must hold 1 to ${Limits.MAX_PATH_LENGTH} characters"

private fun ValidationScope.specific(field: SearchField): Unit = when (field) {
    is SearchField.Text -> weight(field)
    is SearchField.Tag -> separator(field)
    is SearchField.Vector -> dimensions(field)
    is SearchField.Numeric, is SearchField.Geo -> Unit
}

private fun ValidationScope.weight(field: SearchField.Text) {
    val weight = field.weight
    if (weight > 0.0 && weight.isFinite()) return
    fail(SearchField.Text::weight, "must be positive and finite", ViolationCodes.INVALID_NUMBER)
}

private fun ValidationScope.separator(field: SearchField.Tag) {
    val separator = field.separator
    val isPlain = !separator.isWhitespace() && !separator.isISOControl() && !separator.isSurrogate()
    if (isPlain) return
    fail(SearchField.Tag::separator, "must be a visible character", ViolationCodes.INVALID_SEPARATOR)
}

private fun ValidationScope.dimensions(field: SearchField.Vector) {
    if (field.dimensions in 1..Limits.MAX_DIMENSIONS) return
    fail(
        SearchField.Vector::dimensions,
        "must be between 1 and ${Limits.MAX_DIMENSIONS}",
        ViolationCodes.INVALID_DIMENSIONS,
    )
}
