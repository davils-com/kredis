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

package com.davils.kredis.probabilistic.internal

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Key
import com.davils.kredis.probabilistic.ViolationCodes

internal class Merge(val sources: List<Key>, val weights: List<Long> = emptyList()) : Validatable {
    override fun ValidationScope.validate() {
        entries(::sources, sources.size)
        if (weights.isEmpty() || weights.size == sources.size) return
        fail(::weights, "must weigh every source or none", ViolationCodes.MISMATCH)
    }
}
