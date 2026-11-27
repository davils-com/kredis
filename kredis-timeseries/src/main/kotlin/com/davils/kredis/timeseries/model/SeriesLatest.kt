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
import com.davils.kore.core.collection.immutableMap
import com.davils.kredis.core.command.Key

/**
 * The latest sample of a series of a reply of `TS.MGET`. Its `toString` never shows the key, a label or a value.
 *
 * @property key the key of the series.
 * @param labels the labels the command asked for.
 * @property sample the latest sample, or `null` for an empty series.
 * @since 1.0.0
 */
public class SeriesLatest(public val key: Key, labels: Map<String, String>, public val sample: SeriesSample?) {
    /**
     * The labels the command asked for.
     *
     * @since 1.0.0
     */
    public val labels: Map<String, String> = labels.immutableMap()

    override fun equals(other: Any?): Boolean =
        other is SeriesLatest && other.key == key && other.labels == labels && other.sample == sample

    override fun hashCode(): Int = listOf(key, labels, sample).hashCode()

    override fun toString(): String = "SeriesLatest(${labels.size} labels, isEmpty=${sample == null})"
}
