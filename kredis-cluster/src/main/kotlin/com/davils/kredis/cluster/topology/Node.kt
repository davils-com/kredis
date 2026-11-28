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
import com.davils.kore.core.text.SafeText
import com.davils.kredis.core.endpoint.ServerAddress

/**
 * A node of a cluster as `CLUSTER SHARDS` announced it. Its `toString` escapes the id, which the server names,
 * through `SafeText`.
 *
 * @property id the id of the node, as the cluster names it.
 * @property address where the client reaches the node: the announced address after the address map.
 * @property announced the address the cluster announced.
 * @property isPrimary whether the node is the primary of its shard; a replica otherwise.
 * @property isHealthy whether the cluster reported the node as online; a replica that is not is never read from.
 * @since 1.0.0
 */
public class Node(
    public val id: String,
    public val address: ServerAddress,
    public val announced: ServerAddress,
    public val isPrimary: Boolean,
    public val isHealthy: Boolean,
) {
    override fun equals(other: Any?): Boolean = other is Node &&
        other.id == id &&
        other.address == address &&
        other.announced == announced &&
        other.isPrimary == isPrimary &&
        other.isHealthy == isHealthy

    override fun hashCode(): Int = listOf(id, address, announced, isPrimary, isHealthy).hashCode()

    override fun toString(): String {
        val role = PRIMARY.takeIf { isPrimary } ?: REPLICA
        val health = HEALTHY.takeIf { isHealthy } ?: UNHEALTHY
        return "Node(${SafeText.text(id)}, $address, $role, $health)"
    }

    private companion object {
        private const val PRIMARY: String = "primary"
        private const val REPLICA: String = "replica"
        private const val HEALTHY: String = "healthy"
        private const val UNHEALTHY: String = "unhealthy"
    }
}
