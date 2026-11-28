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

package com.davils.kredis.patterns.internal

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.report.ValidationReport
import com.davils.kore.core.validation.validate
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.internal.Rules.keyed

internal class KeyInput(val key: String, private val code: ViolationCode, private val isTag: Boolean = false) :
    Validatable {
    override fun ValidationScope.validate() {
        keyed(property = ::key, key = key, code = code, isTag = isTag)
    }

    fun refusal(subject: String): ClientFailure? = refusalOf(validate(subject))

    companion object {
        fun refusalOf(report: ValidationReport): ClientFailure? {
            if (report.isValid) return null
            return ClientFailure.Invalid(report)
        }
    }
}
