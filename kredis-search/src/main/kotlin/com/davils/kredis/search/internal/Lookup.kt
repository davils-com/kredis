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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.search.Limits
import com.davils.kredis.search.ViolationCodes
import com.davils.kredis.search.query.Query

internal class Lookup(val index: String, val query: Query, val distance: Int? = null, val dialect: Int? = null) :
    Validatable {
    override fun ValidationScope.validate() {
        checkName(::index, index)
        checkQuery(::query, query)
        dialect?.let { found -> checkDialect(::dialect, found) }
        val found = distance ?: return
        checkSpellable()
        if (found in 1..Limits.MAX_SPELL_DISTANCE) return
        fail(::distance, "must be between 1 and ${Limits.MAX_SPELL_DISTANCE}", ViolationCodes.INVALID_NUMBER)
    }

    private fun ValidationScope.checkSpellable() {
        if (Keywords.isSpellOption(index)) fail(::index, SPELL_MESSAGE, ViolationCodes.RESERVED_WORD)
        if (Keywords.isSpellOption(QueryText.render(query))) fail(::query, SPELL_MESSAGE, ViolationCodes.RESERVED_WORD)
    }

    private companion object {
        const val SPELL_MESSAGE: String = "must not be an option of FT.SPELLCHECK, which the server reads anywhere"
    }
}
