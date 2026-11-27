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

package com.davils.kredis.probabilistic.digest

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.internal.FRACTION

internal class TrimmedMean(val low: Double, val high: Double) : Validatable {
    override fun ValidationScope.validate() {
        if (low !in FRACTION) fail(::low, FRACTION_MESSAGE, ViolationCodes.INVALID_NUMBER)
        if (high !in FRACTION) fail(::high, FRACTION_MESSAGE, ViolationCodes.INVALID_NUMBER)
        if (low < high) return
        fail(::high, "must lie above the low fraction", ViolationCodes.MISMATCH)
    }

    private companion object {
        private const val FRACTION_MESSAGE: String = "must be a fraction between 0 and 1"
    }
}
