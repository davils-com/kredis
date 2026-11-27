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

package com.davils.kredis.cluster.internal

import com.davils.kredis.cluster.Slots
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.endpoint.ServerAddress

internal class SlotTable private constructor(private val routes: List<Route?>, val primaries: List<ServerAddress>) {
    val isEmpty: Boolean get() = primaries.isEmpty()

    val isComplete: Boolean get() = routes.all { route -> route != null }

    fun routeOf(slot: Int): Route? = routes[slot]

    fun moved(slot: Int, owner: ServerAddress): SlotTable {
        val changed = routes.toMutableList()
        changed[slot] = Route(owner, emptyList())
        return SlotTable(changed, (primaries + owner).distinct())
    }

    companion object {
        val EMPTY: SlotTable = SlotTable(List(Slots.COUNT) { null }, emptyList())

        fun of(topology: Topology): SlotTable {
            val routes = arrayOfNulls<Route>(Slots.COUNT)
            topology.shards.forEach { shard ->
                val healthy = shard.replicas.filter(Node::isHealthy)
                val route = Route(shard.primary.address, healthy.map(Node::address))
                shard.slots.forEach { range -> range.forEach { slot -> routes[slot] = route } }
            }
            val primaries = topology.shards.map { shard -> shard.primary.address }
            return SlotTable(routes.toList(), primaries.distinct())
        }
    }
}
