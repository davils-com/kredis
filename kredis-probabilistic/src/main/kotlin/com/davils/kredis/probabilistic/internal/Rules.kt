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

import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.probabilistic.Limits
import com.davils.kredis.probabilistic.ViolationCodes
import kotlin.reflect.KProperty

internal val ANY_NUMBER: ClosedFloatingPointRange<Double> = Double.NEGATIVE_INFINITY..Double.POSITIVE_INFINITY

internal val FRACTION: ClosedFloatingPointRange<Double> = 0.0..1.0

internal val POSITIVE: LongRange = 1..Long.MAX_VALUE

internal fun ValidationScope.entries(property: KProperty<*>, size: Int) {
    if (size in 1..Limits.MAX_ITEMS) return
    fail(property, "must hold 1 to ${Limits.MAX_ITEMS} entries", ViolationCodes.INVALID_ITEMS)
}

internal fun ValidationScope.rate(property: KProperty<*>, value: Double) {
    if (value > 0.0 && value < 1.0) return
    fail(property, "must lie strictly between 0 and 1", ViolationCodes.INVALID_RATE)
}

internal fun ValidationScope.size(property: KProperty<*>, value: Long, range: LongRange) {
    if (value in range) return
    val upper = " and at most ${range.last}".takeIf { range.last != Long.MAX_VALUE }.orEmpty()
    fail(property, "must be at least ${range.first}$upper", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.size(property: KProperty<*>, value: Long?, range: LongRange) {
    val present = value ?: return
    size(property, present, range)
}

internal fun ValidationScope.numbers(
    property: KProperty<*>,
    values: List<Double>,
    range: ClosedFloatingPointRange<Double>,
) {
    entries(property, values.size)
    each(property, values) { value ->
        if (value !in range) fail("must be a number between ${range.start} and ${range.endInclusive}", INVALID)
    }
}

internal fun ValidationScope.counts(property: KProperty<*>, values: Collection<Long>) {
    entries(property, values.size)
    each(property, values) { value ->
        if (value < 0) fail("must not be negative", INVALID)
    }
}

private val INVALID = ViolationCodes.INVALID_NUMBER
