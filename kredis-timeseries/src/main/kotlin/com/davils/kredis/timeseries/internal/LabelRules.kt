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

package com.davils.kredis.timeseries.internal

import com.davils.kredis.timeseries.Limits

internal object LabelRules {
    private const val RESERVED: String = "=!(),"

    private val keywords: Set<String> = setOf(
        "AGGREGATION",
        "ALIGN",
        "BUCKETTIMESTAMP",
        "CHUNK_SIZE",
        "COMPRESSED",
        "COUNT",
        "DUPLICATE_POLICY",
        "EMPTY",
        "ENCODING",
        "FILTER",
        "FILTER_BY_TS",
        "FILTER_BY_VALUE",
        "GROUPBY",
        "IGNORE",
        "LABELS",
        "LATEST",
        "ON_DUPLICATE",
        "REDUCE",
        "RETENTION",
        "SELECTED_LABELS",
        "TIMESTAMP",
        "UNCOMPRESSED",
        "WITHLABELS",
    )

    fun isValid(text: String): Boolean {
        val isSized = text.length in 1..Limits.MAX_LABEL_LENGTH
        return isSized && text.none(::isReserved) && text.uppercase() !in keywords && isWellFormed(text)
    }

    private fun isWellFormed(text: String): Boolean {
        val bytes = text.encodeToByteArray()
        return bytes.decodeToString() == text
    }

    private fun isReserved(character: Char): Boolean =
        character in RESERVED || character.isWhitespace() || character.isISOControl()
}
