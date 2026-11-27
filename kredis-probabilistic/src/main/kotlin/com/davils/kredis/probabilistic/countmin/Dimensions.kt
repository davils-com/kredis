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

package com.davils.kredis.probabilistic.countmin

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.probabilistic.internal.POSITIVE
import com.davils.kredis.probabilistic.internal.size

internal class Dimensions(val width: Long, val depth: Long) : Validatable {
    override fun ValidationScope.validate() {
        size(::width, width, POSITIVE)
        size(::depth, depth, POSITIVE)
    }
}
