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

internal class Completion(val text: String, val score: Double? = null, val max: Long? = null) : Validatable {
    override fun ValidationScope.validate() {
        checkTerm(::text, text)
        score?.let { found ->
            val isScore = found >= 0.0 && found.isFinite()
            if (!isScore) fail(::score, "must be finite and not negative", ViolationCodes.INVALID_NUMBER)
        }
        val most = max ?: return
        if (most in 1..Limits.MAX_SUGGESTIONS) return
        fail(::max, "must be between 1 and ${Limits.MAX_SUGGESTIONS}", ViolationCodes.INVALID_NUMBER)
    }
}
