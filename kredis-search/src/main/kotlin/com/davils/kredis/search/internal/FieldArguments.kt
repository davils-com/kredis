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

import com.davils.kredis.core.codec.Numbers
import com.davils.kredis.search.index.SearchField

internal object FieldArguments {
    private const val AS: String = "AS"
    private const val SORTABLE: String = "SORTABLE"
    private const val VECTOR_ARGUMENTS: Int = 6

    fun of(field: SearchField): List<String> {
        val alias = field.alias?.let { name -> listOf(AS, name) }.orEmpty()
        return listOf(field.path) + alias + typeOf(field)
    }

    private fun typeOf(field: SearchField): List<String> = when (field) {
        is SearchField.Text -> textOf(field)
        is SearchField.Numeric -> listOf("NUMERIC") + sortable(field.isSortable)
        is SearchField.Tag -> tagOf(field)
        is SearchField.Geo -> listOf("GEO")
        is SearchField.Vector -> vectorOf(field)
    }

    private fun textOf(field: SearchField.Text): List<String> {
        val isWeighted = field.weight != SearchField.DEFAULT_WEIGHT
        val weight = optional(isWeighted, "WEIGHT", Numbers.text(field.weight))
        return listOf("TEXT") + weight + optional(!field.isStemmed, "NOSTEM") + sortable(field.isSortable)
    }

    private fun tagOf(field: SearchField.Tag): List<String> {
        val isSeparated = field.separator != SearchField.DEFAULT_SEPARATOR
        val separator = optional(isSeparated, "SEPARATOR", field.separator.toString())
        return listOf("TAG") + separator + optional(field.isCaseSensitive, "CASESENSITIVE") + sortable(field.isSortable)
    }

    private fun vectorOf(field: SearchField.Vector): List<String> = listOf(
        "VECTOR",
        field.algorithm.token,
        VECTOR_ARGUMENTS.toString(),
        "TYPE",
        field.type.token,
        "DIM",
        field.dimensions.toString(),
        "DISTANCE_METRIC",
        field.metric.token,
    )

    private fun sortable(isSortable: Boolean): List<String> = optional(isSortable, SORTABLE)

    private fun optional(isPresent: Boolean, vararg words: String): List<String> {
        if (!isPresent) return emptyList()
        return words.toList()
    }
}
