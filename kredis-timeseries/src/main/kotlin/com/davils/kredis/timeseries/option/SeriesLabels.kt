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

package com.davils.kredis.timeseries.option

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * Which labels a reply of many series carries.
 *
 * @since 1.0.0
 */
public sealed interface SeriesLabels {
    /**
     * No labels.
     *
     * @since 1.0.0
     */
    public object None : SeriesLabels {
        override fun toString(): String = "None"
    }

    /**
     * Every label, `WITHLABELS`.
     *
     * @since 1.0.0
     */
    public object All : SeriesLabels {
        override fun toString(): String = "All"
    }

    /**
     * The labels of the given names, `SELECTED_LABELS`. Every name is checked like a label, so that no name can
     * become a keyword of the command.
     *
     * @param names the names, 1 to `Limits.MAX_LABELS`.
     * @since 1.0.0
     */
    public class Selected(names: List<String>) : SeriesLabels {
        /**
         * The names.
         *
         * @since 1.0.0
         */
        public val names: List<String> = names.immutableList()

        override fun equals(other: Any?): Boolean = other is Selected && other.names == names

        override fun hashCode(): Int = names.hashCode()

        override fun toString(): String = "Selected(${names.size} names)"
    }
}
