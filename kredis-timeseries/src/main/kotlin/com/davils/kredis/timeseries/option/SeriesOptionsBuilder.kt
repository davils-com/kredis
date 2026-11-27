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

package com.davils.kredis.timeseries.option

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration

/**
 * Describes a series for `TS.CREATE` or the changes of `TS.ALTER`. Every setting left `null`, as it is by default,
 * keeps the default of the server or the current setting of the series. Not thread safe; it is used once, inside the
 * block of `TimeSeries.create` or `TimeSeries.alter`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SeriesOptionsBuilder internal constructor(internal val isCreating: Boolean) :
    ValidatingBuilder<SeriesOptions>() {
    internal val labels: MutableMap<String, String> = linkedMapOf()

    override val subject: String get() = "time series"

    /**
     * How long samples are kept, in whole milliseconds; zero keeps them forever. It must not be negative or infinite.
     *
     * @since 1.0.0
     */
    public var retention: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the samples are stored; only `TS.CREATE` takes it.
     *
     * @since 1.0.0
     */
    public var encoding: SeriesEncoding? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The size of a chunk in bytes, a multiple of 8 from `Limits.MIN_CHUNK_SIZE` to `Limits.MAX_CHUNK_SIZE`.
     *
     * @since 1.0.0
     */
    public var chunkSize: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What the series does with a sample whose timestamp it already holds.
     *
     * @since 1.0.0
     */
    public var duplicatePolicy: SeriesDuplicatePolicy? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a label, or replaces the value of a label of this name; `TS.ALTER` replaces every label of the series.
     * The name and the value must be valid labels, at most `Limits.MAX_LABELS` of them.
     *
     * @param name the name.
     * @param value the value.
     * @since 1.0.0
     */
    public fun label(name: String, value: String) {
        checkOpen()
        labels[name] = value
    }

    override fun assemble(): SeriesOptions = SeriesOptions(this)
}
