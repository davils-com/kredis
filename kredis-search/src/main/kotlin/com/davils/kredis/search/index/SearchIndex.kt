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

package com.davils.kredis.search.index

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.search.Limits
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.internal.checkExpression
import com.davils.kredis.search.internal.checkName
import com.davils.kredis.search.internal.checkSchemaField

/**
 * An index as [SearchIndexBuilder] describes it.
 *
 * @since 1.0.0
 */
public class SearchIndex internal constructor(builder: SearchIndexBuilder) : Validatable {
    /**
     * The name of the index.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * What the index reads its documents from.
     *
     * @since 1.0.0
     */
    public val target: SearchTarget = builder.target

    /**
     * The prefixes of the keys the index reads.
     *
     * @since 1.0.0
     */
    public val prefixes: List<String> = builder.prefixes.immutableList()

    /**
     * The expression a document must satisfy, or `null`.
     *
     * @since 1.0.0
     */
    public val filter: String? = builder.filter

    /**
     * The language of stemming, or `null`.
     *
     * @since 1.0.0
     */
    public val language: String? = builder.language

    /**
     * The fields of the schema.
     *
     * @since 1.0.0
     */
    public val fields: List<SearchField> = builder.fields.immutableList()

    override fun ValidationScope.validate() {
        checkName(::name, name)
        language?.let { found -> checkName(::language, found) }
        checkExpression(::filter, filter)
        checkPrefixes()
        if (fields.isEmpty()) fail(::fields, "must name at least one field", ViolationCodes.MISSING_FIELDS)
        if (fields.size > Limits.MAX_FIELDS) {
            fail(::fields, "must name at most ${Limits.MAX_FIELDS} fields", ViolationCodes.TOO_MANY)
            return
        }
        each(::fields, fields) { field -> checkSchemaField(field) }
    }

    override fun toString(): String = "SearchIndex($name, $target, ${fields.size} fields)"

    private fun ValidationScope.checkPrefixes() {
        if (prefixes.size > Limits.MAX_PREFIXES) {
            fail(::prefixes, "must hold at most ${Limits.MAX_PREFIXES} prefixes", ViolationCodes.TOO_MANY)
            return
        }
        each(::prefixes, prefixes) { prefix ->
            if (prefix.isBlank()) fail("must not be blank", ViolationCodes.INVALID_NAME)
        }
    }
}
