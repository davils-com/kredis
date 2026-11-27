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

package com.davils.kredis.timeseries.model

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kredis.core.command.Key

/**
 * A series of a reply of `TS.MRANGE` with its labels and samples. Its `toString` never shows the key, a label or a
 * value.
 *
 * @property key the key of the series, or the label and value of its group for a grouped range.
 * @param labels the labels the range asked for.
 * @param samples the samples, in the order of the range.
 * @since 1.0.0
 */
public class Series(public val key: Key, labels: Map<String, String>, samples: List<SeriesSample>) {
    /**
     * The labels the range asked for.
     *
     * @since 1.0.0
     */
    public val labels: Map<String, String> = labels.immutableMap()

    /**
     * The samples, in the order of the range.
     *
     * @since 1.0.0
     */
    public val samples: List<SeriesSample> = samples.immutableList()

    override fun equals(other: Any?): Boolean =
        other is Series && other.key == key && other.labels == labels && other.samples == samples

    override fun hashCode(): Int = listOf(key, labels, samples).hashCode()

    override fun toString(): String = "Series(${labels.size} labels, ${samples.size} samples)"
}
