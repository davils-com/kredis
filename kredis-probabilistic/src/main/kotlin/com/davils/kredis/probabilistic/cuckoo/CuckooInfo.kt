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

package com.davils.kredis.probabilistic.cuckoo

/**
 * What `CF.INFO` tells about a cuckoo filter.
 *
 * @property size the memory the filter uses, in bytes.
 * @property buckets the number of buckets.
 * @property filters the number of sub-filters.
 * @property items the number of items added.
 * @property deleted the number of items deleted.
 * @property bucketSize the number of items in a bucket.
 * @property expansion the growth factor.
 * @property maxIterations the most attempts to swap items.
 * @since 1.0.0
 */
public class CuckooInfo(
    public val size: Long,
    public val buckets: Long,
    public val filters: Long,
    public val items: Long,
    public val deleted: Long,
    public val bucketSize: Long,
    public val expansion: Long,
    public val maxIterations: Long,
) {
    private val parts: List<Long>
        get() = listOf(size, buckets, filters, items, deleted, bucketSize, expansion, maxIterations)

    override fun equals(other: Any?): Boolean = other is CuckooInfo && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "CuckooInfo(size=$size, buckets=$buckets, filters=$filters, items=$items, " +
        "deleted=$deleted, bucketSize=$bucketSize, expansion=$expansion, maxIterations=$maxIterations)"
}
