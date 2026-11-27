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

package com.davils.kredis.commands.stream

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap

/**
 * The entries of a consumer group that were delivered and not acknowledged, as the summary of `XPENDING` gives it.
 *
 * @property count how many entries are pending.
 * @property lowest the lowest pending id, or `null` when none is pending.
 * @property highest the highest pending id, or `null` when none is pending.
 * @param consumers how many entries each consumer holds.
 * @since 1.0.0
 */
public class PendingSummary(
    public val count: Long,
    public val lowest: StreamId?,
    public val highest: StreamId?,
    consumers: Map<String, Long>,
) {
    /**
     * How many entries each consumer holds.
     *
     * @since 1.0.0
     */
    public val consumers: Map<String, Long> = consumers.immutableMap()

    override fun equals(other: Any?): Boolean = other is PendingSummary &&
        other.count == count &&
        other.lowest == lowest &&
        other.highest == highest &&
        other.consumers == consumers

    override fun hashCode(): Int = listOf(count, lowest, highest, consumers).hashCode()

    override fun toString(): String = "PendingSummary(count=$count, ${consumers.size} consumers)"
}
