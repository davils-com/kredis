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

package com.davils.kredis.cluster.topology

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * A shard of a cluster: the slots it serves, its primary and its replicas. A topology from `CLUSTER SHARDS` never
 * names a slot twice, in one shard or across shards; an answer that does is refused as a whole.
 *
 * @param slots the ranges of the slots the shard serves.
 * @property primary the primary.
 * @param replicas the replicas.
 * @since 1.0.0
 */
public class Shard(slots: List<IntRange>, public val primary: Node, replicas: List<Node>) {
    /**
     * The ranges of the slots the shard serves, in the order the cluster announced them.
     *
     * @since 1.0.0
     */
    public val slots: List<IntRange> = slots.immutableList()

    /**
     * The replicas, in the order the cluster announced them.
     *
     * @since 1.0.0
     */
    public val replicas: List<Node> = replicas.immutableList()

    override fun equals(other: Any?): Boolean =
        other is Shard && other.slots == slots && other.primary == primary && other.replicas == replicas

    override fun hashCode(): Int = listOf(slots, primary, replicas).hashCode()

    override fun toString(): String = "Shard(${slots.sumOf { range -> range.last - range.first + 1 }} slots, " +
        "primary=$primary, ${replicas.size} replicas)"
}
