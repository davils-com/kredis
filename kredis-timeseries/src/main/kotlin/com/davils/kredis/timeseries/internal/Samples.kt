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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Key
import com.davils.kredis.timeseries.Limits
import com.davils.kredis.timeseries.ViolationCodes
import com.davils.kredis.timeseries.model.SeriesSample

internal class Samples(val samples: List<Pair<Key, SeriesSample>>) : Validatable {
    override fun ValidationScope.validate() {
        if (samples.size !in 1..Limits.MAX_SAMPLES) {
            fail(::samples, "must hold 1 to ${Limits.MAX_SAMPLES} samples", ViolationCodes.TOO_MANY)
            return
        }
        each(::samples, samples) { (_, sample) ->
            number(SeriesSample::value, sample.value)
            timestamp(SeriesSample::timestamp, sample.timestamp)
        }
    }
}
