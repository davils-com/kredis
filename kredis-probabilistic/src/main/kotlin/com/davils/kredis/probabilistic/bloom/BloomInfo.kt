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

package com.davils.kredis.probabilistic.bloom

import com.davils.kredis.probabilistic.internal.shown

/**
 * What `BF.INFO` tells about a Bloom filter.
 *
 * @property capacity the number of items the filter holds at its error rate.
 * @property size the memory the filter uses, in bytes.
 * @property filters the number of sub-filters.
 * @property items the number of items added.
 * @property expansion the growth factor, or `null` for a filter that does not scale.
 * @since 1.0.0
 */
public class BloomInfo(
    public val capacity: Long,
    public val size: Long,
    public val filters: Long,
    public val items: Long,
    public val expansion: Long?,
) {
    private val parts: List<Long?> get() = listOf(capacity, size, filters, items, expansion)

    override fun equals(other: Any?): Boolean = other is BloomInfo && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String =
        "BloomInfo(capacity=$capacity, size=$size, filters=$filters, items=$items, expansion=${shown(expansion)})"
}
