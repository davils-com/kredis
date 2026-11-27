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
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * What `TS.INFO` tells about a series. Its `toString` never shows a label or a key.
 *
 * @property totalSamples the number of samples.
 * @property firstTimestamp the timestamp of the first sample, or `null` for an empty series.
 * @property lastTimestamp the timestamp of the last sample, or `null` for an empty series.
 * @property retention how long samples are kept; zero keeps them forever.
 * @param labels the labels.
 * @param rules the compaction rules.
 * @since 1.0.0
 */
public class SeriesInfo(
    public val totalSamples: Long,
    public val firstTimestamp: Instant?,
    public val lastTimestamp: Instant?,
    public val retention: Duration,
    labels: Map<String, String>,
    rules: List<SeriesRule>,
) {
    /**
     * The labels.
     *
     * @since 1.0.0
     */
    public val labels: Map<String, String> = labels.immutableMap()

    /**
     * The compaction rules.
     *
     * @since 1.0.0
     */
    public val rules: List<SeriesRule> = rules.immutableList()

    private val parts: List<Any?> get() = listOf(totalSamples, firstTimestamp, lastTimestamp, retention, labels, rules)

    override fun equals(other: Any?): Boolean = other is SeriesInfo && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String =
        "SeriesInfo(totalSamples=$totalSamples, retention=$retention, ${labels.size} labels, ${rules.size} rules)"
}
