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

package com.davils.kredis.timeseries.model

import kotlin.time.Instant

/**
 * A sample of a series. Its `toString` shows the timestamp but never the value.
 *
 * @property timestamp the timestamp, in whole milliseconds since the epoch on the server.
 * @property value the value.
 * @since 1.0.0
 */
public class SeriesSample(public val timestamp: Instant, public val value: Double) {
    override fun equals(other: Any?): Boolean =
        other is SeriesSample && other.timestamp == timestamp && other.value.equals(value)

    override fun hashCode(): Int = timestamp.hashCode() * HASH_FACTOR + value.hashCode()

    override fun toString(): String = "SeriesSample(timestamp=$timestamp)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
