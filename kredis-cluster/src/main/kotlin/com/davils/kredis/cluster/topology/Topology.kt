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
 * The shards of a cluster as the last refresh of its topology found them.
 *
 * @param shards the shards.
 * @since 1.0.0
 */
public class Topology(shards: List<Shard>) {
    /**
     * The shards, in the order the cluster announced them.
     *
     * @since 1.0.0
     */
    public val shards: List<Shard> = shards.immutableList()

    /**
     * Every node: the primary of each shard and then its replicas.
     *
     * @since 1.0.0
     */
    public val nodes: List<Node>
        get() = shards.flatMap { shard -> listOf(shard.primary) + shard.replicas }

    override fun equals(other: Any?): Boolean = other is Topology && other.shards == shards

    override fun hashCode(): Int = shards.hashCode()

    override fun toString(): String = "Topology(${shards.size} shards, ${nodes.size} nodes)"

    /**
     * The topology before the first refresh.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topology without shards.
         *
         * @since 1.0.0
         */
        public val EMPTY: Topology = Topology(emptyList())
    }
}
