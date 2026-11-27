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

package com.davils.kredis.probabilistic.digest

/**
 * What `TDIGEST.INFO` tells about a t-digest.
 *
 * @property compression the compression, which trades accuracy for memory.
 * @property capacity the number of centroids the t-digest holds.
 * @property mergedNodes the number of merged centroids.
 * @property unmergedNodes the number of centroids still to merge.
 * @property mergedWeight the weight of the merged centroids.
 * @property unmergedWeight the weight of the centroids still to merge.
 * @property observations the number of observations added.
 * @property compressions the number of compressions so far.
 * @since 1.0.0
 */
public class DigestInfo(
    public val compression: Long,
    public val capacity: Long,
    public val mergedNodes: Long,
    public val unmergedNodes: Long,
    public val mergedWeight: Double,
    public val unmergedWeight: Double,
    public val observations: Long,
    public val compressions: Long,
) {
    private val parts: List<Any>
        get() = listOf(
            compression,
            capacity,
            mergedNodes,
            unmergedNodes,
            mergedWeight,
            unmergedWeight,
            observations,
            compressions,
        )

    override fun equals(other: Any?): Boolean = other is DigestInfo && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "DigestInfo(compression=$compression, capacity=$capacity, " +
        "mergedNodes=$mergedNodes, unmergedNodes=$unmergedNodes, mergedWeight=$mergedWeight, " +
        "unmergedWeight=$unmergedWeight, observations=$observations, compressions=$compressions)"
}
