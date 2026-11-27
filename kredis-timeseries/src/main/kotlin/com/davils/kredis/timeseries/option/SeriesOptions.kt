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
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.timeseries.Limits
import com.davils.kredis.timeseries.ViolationCodes
import com.davils.kredis.timeseries.internal.labelPairs
import com.davils.kredis.timeseries.internal.shown
import kotlin.time.Duration

/**
 * A series as [SeriesOptionsBuilder] describes it. Its `toString` never shows a label.
 *
 * @since 1.0.0
 */
public class SeriesOptions internal constructor(builder: SeriesOptionsBuilder) : Validatable {
    private val isCreating: Boolean = builder.isCreating

    /**
     * How long samples are kept, or `null` for the default or the current setting.
     *
     * @since 1.0.0
     */
    public val retention: Duration? = builder.retention

    /**
     * How samples are stored, or `null` for the default.
     *
     * @since 1.0.0
     */
    public val encoding: SeriesEncoding? = builder.encoding

    /**
     * The size of a chunk in bytes, or `null` for the default or the current setting.
     *
     * @since 1.0.0
     */
    public val chunkSize: Long? = builder.chunkSize

    /**
     * What the series does with a duplicate timestamp, or `null` for the default or the current setting.
     *
     * @since 1.0.0
     */
    public val duplicatePolicy: SeriesDuplicatePolicy? = builder.duplicatePolicy

    /**
     * The labels.
     *
     * @since 1.0.0
     */
    public val labels: Map<String, String> = builder.labels.immutableMap()

    override fun ValidationScope.validate() {
        val isRetained = retention?.let { found -> !found.isNegative() && found.isFinite() } != false
        if (!isRetained) fail(::retention, "must not be negative or infinite", ViolationCodes.INVALID_DURATION)
        val isSized = chunkSize?.let(::isChunkSize) != false
        if (!isSized) {
            fail(
                ::chunkSize,
                "must be a multiple of 8 between ${Limits.MIN_CHUNK_SIZE} and ${Limits.MAX_CHUNK_SIZE}",
                ViolationCodes.INVALID_CHUNK_SIZE,
            )
        }
        labelPairs(::labels, labels)
        if (isCreating || encoding == null) return
        fail(::encoding, "can only be set when a series is created", ViolationCodes.NOT_APPLICABLE)
    }

    override fun toString(): String =
        "SeriesOptions(retention=${shown(retention)}, chunkSize=${shown(chunkSize)}, ${labels.size} labels)"

    private fun isChunkSize(size: Long): Boolean =
        size in Limits.MIN_CHUNK_SIZE..Limits.MAX_CHUNK_SIZE && size % CHUNK_ALIGNMENT == 0L

    private companion object {
        private const val CHUNK_ALIGNMENT: Long = 8
    }
}
