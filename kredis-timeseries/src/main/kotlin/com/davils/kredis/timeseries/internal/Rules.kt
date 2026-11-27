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

import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.timeseries.Limits
import com.davils.kredis.timeseries.ViolationCodes
import com.davils.kredis.timeseries.filter.SeriesFilter
import com.davils.kredis.timeseries.option.SeriesBound
import com.davils.kredis.timeseries.option.SeriesTimestamp
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val LABEL_MESSAGE: String = "must be 1 to ${Limits.MAX_LABEL_LENGTH} characters without blanks, " +
    "control characters or any of =!(), and must not spell a keyword"

internal fun ValidationScope.label(property: KProperty<*>, text: String) {
    if (LabelRules.isValid(text)) return
    fail(property, LABEL_MESSAGE, ViolationCodes.INVALID_LABEL)
}

internal fun ValidationScope.labelPairs(property: KProperty<*>, labels: Map<String, String>) {
    if (labels.size > Limits.MAX_LABELS) {
        fail(property, "must hold at most ${Limits.MAX_LABELS} labels", ViolationCodes.TOO_MANY)
        return
    }
    each(property, labels.entries.toList()) { (name, value) ->
        val isValid = LabelRules.isValid(name) && LabelRules.isValid(value)
        if (!isValid) fail(LABEL_MESSAGE, ViolationCodes.INVALID_LABEL)
    }
}

internal fun ValidationScope.labelNames(property: KProperty<*>, names: List<String>) {
    if (names.size !in 1..Limits.MAX_LABELS) {
        fail(property, "must name 1 to ${Limits.MAX_LABELS} labels", ViolationCodes.TOO_MANY)
        return
    }
    each(property, names) { name ->
        if (!LabelRules.isValid(name)) fail(LABEL_MESSAGE, ViolationCodes.INVALID_LABEL)
    }
}

internal fun ValidationScope.seriesFilters(property: KProperty<*>, filters: List<SeriesFilter>) {
    if (filters.size !in 1..Limits.MAX_FILTERS) {
        fail(property, "must hold 1 to ${Limits.MAX_FILTERS} filters", ViolationCodes.TOO_MANY)
        return
    }
    if (filters.none(SeriesFilter::isMatching)) {
        fail(property, "must hold a filter that matches series on its own", ViolationCodes.INVALID_FILTER)
    }
    each(property, filters) { filter -> filter(filter) }
}

internal fun ValidationScope.number(property: KProperty<*>, value: Double) {
    if (!value.isNaN()) return
    fail(property, "must not be NaN", ViolationCodes.INVALID_NUMBER)
}

internal fun ValidationScope.bucket(property: KProperty<*>, bucket: Duration) {
    if (bucket >= 1.milliseconds && bucket.isFinite()) return
    fail(property, "must be at least a millisecond and finite", ViolationCodes.INVALID_BUCKET)
}

internal fun ValidationScope.timestamp(property: KProperty<*>, instant: Instant?) {
    val present = instant ?: return
    if (present.toEpochMilliseconds() >= 0) return
    fail(property, "must not lie before the epoch", ViolationCodes.INVALID_TIMESTAMP)
}

internal fun SeriesBound.instantOrNull(): Instant? = (this as? SeriesBound.At)?.instant

internal fun SeriesTimestamp.instantOrNull(): Instant? = (this as? SeriesTimestamp.At)?.instant

private fun ValidationScope.filter(filter: SeriesFilter) {
    if (!LabelRules.isValid(filter.label)) fail(SeriesFilter::label, LABEL_MESSAGE, ViolationCodes.INVALID_LABEL)
    if (!isListed(filter)) return
    if (filter.values.all(LabelRules::isValid)) return
    fail("must hold only values that are valid labels", ViolationCodes.INVALID_LABEL)
}

private fun ValidationScope.isListed(filter: SeriesFilter): Boolean {
    val size = filter.values.size
    val isEmpty = filter.isListing && size == 0
    if (isEmpty) fail("must list at least one value", ViolationCodes.INVALID_FILTER)
    val isTooLong = size > Limits.MAX_FILTER_VALUES
    if (isTooLong) fail("must list at most ${Limits.MAX_FILTER_VALUES} values", ViolationCodes.TOO_MANY)
    return !isEmpty && !isTooLong
}
