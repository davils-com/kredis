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

package com.davils.kredis.timeseries.filter

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * A filter of series by one of their labels, as `TS.MRANGE`, `TS.MGET` and `TS.QUERYINDEX` take it. A filter is
 * checked when the command is built: its label and every value must be a valid label, so that no input can add a
 * second condition or change the command; a command with an invalid filter is never built. Its `toString` shows the
 * label but never a value.
 *
 * @since 1.0.0
 */
public sealed class SeriesFilter {
    /**
     * The name of the label.
     *
     * @since 1.0.0
     */
    public abstract val label: String

    /**
     * Whether the filter selects series on its own; a command needs at least one such filter.
     *
     * @since 1.0.0
     */
    public abstract val isMatching: Boolean

    internal abstract val values: List<String>

    internal abstract val isListing: Boolean

    internal abstract val text: String

    final override fun equals(other: Any?): Boolean =
        other is SeriesFilter && other.javaClass == javaClass && other.label == label && other.values == values

    final override fun hashCode(): Int = label.hashCode() * HASH_FACTOR + values.hashCode()

    final override fun toString(): String = "${javaClass.simpleName}(label=$label, ${values.size} values)"

    /**
     * The label equals the value, `label=value`.
     *
     * @property label the name of the label.
     * @property value the value.
     * @since 1.0.0
     */
    public class Equal(override val label: String, public val value: String) : SeriesFilter() {
        override val isMatching: Boolean get() = true

        override val values: List<String> get() = listOf(value)

        override val isListing: Boolean get() = false

        override val text: String get() = "$label=$value"
    }

    /**
     * The label differs from the value or is missing, `label!=value`.
     *
     * @property label the name of the label.
     * @property value the value.
     * @since 1.0.0
     */
    public class NotEqual(override val label: String, public val value: String) : SeriesFilter() {
        override val isMatching: Boolean get() = false

        override val values: List<String> get() = listOf(value)

        override val isListing: Boolean get() = false

        override val text: String get() = "$label!=$value"
    }

    /**
     * The series has the label, `label!=`.
     *
     * @property label the name of the label.
     * @since 1.0.0
     */
    public class Present(override val label: String) : SeriesFilter() {
        override val isMatching: Boolean get() = false

        override val values: List<String> get() = emptyList()

        override val isListing: Boolean get() = false

        override val text: String get() = "$label!="
    }

    /**
     * The series lacks the label, `label=`.
     *
     * @property label the name of the label.
     * @since 1.0.0
     */
    public class Absent(override val label: String) : SeriesFilter() {
        override val isMatching: Boolean get() = false

        override val values: List<String> get() = emptyList()

        override val isListing: Boolean get() = false

        override val text: String get() = "$label="
    }

    /**
     * The label equals one of the values, `label=(a,b)`.
     *
     * @property label the name of the label.
     * @param values the values, 1 to `Limits.MAX_FILTER_VALUES`.
     * @since 1.0.0
     */
    public class Among(override val label: String, values: List<String>) : SeriesFilter() {
        override val values: List<String> = values.immutableList()

        override val isMatching: Boolean get() = true

        override val isListing: Boolean get() = true

        override val text: String get() = this.values.joinToString(separator = ",", prefix = "$label=(", postfix = ")")
    }

    /**
     * The label equals none of the values or is missing, `label!=(a,b)`.
     *
     * @property label the name of the label.
     * @param values the values, 1 to `Limits.MAX_FILTER_VALUES`.
     * @since 1.0.0
     */
    public class NotAmong(override val label: String, values: List<String>) : SeriesFilter() {
        override val values: List<String> = values.immutableList()

        override val isMatching: Boolean get() = false

        override val isListing: Boolean get() = true

        override val text: String get() = this.values.joinToString(separator = ",", prefix = "$label!=(", postfix = ")")
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
