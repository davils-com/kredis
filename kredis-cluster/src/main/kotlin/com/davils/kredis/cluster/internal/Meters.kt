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

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.orThrow

internal class Meters(private val registry: MeterRegistry) {
    val redirects: Family<Counter> = counted(REDIRECTS) {
        description = "The redirects of the commands of a cluster, by kind: moved, ask, refused or exhausted."
        labelKeys(CLUSTER, KIND)
    }

    val refreshes: Family<Counter> = counted(REFRESHES) {
        description = "The refreshes of the topology of a cluster, by outcome."
        labelKeys(CLUSTER, OUTCOME)
    }

    val crossSlot: Family<Counter> = counted(CROSS_SLOT) {
        description = "The calls of a cluster that were refused because their keys span several hash slots."
        labelKeys(CLUSTER)
    }

    val replicaReads: Family<Counter> = counted(REPLICA_READS) {
        description = "The reads of a cluster that were meant for a replica, by where they ran: replica or primary."
        labelKeys(CLUSTER, TARGET)
    }

    private fun counted(name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    companion object {
        const val REDIRECTS: String = "kredis.cluster.redirects"
        const val REFRESHES: String = "kredis.cluster.refreshes"
        const val CROSS_SLOT: String = "kredis.cluster.refusals"
        const val REPLICA_READS: String = "kredis.cluster.replica.reads"
        const val CLUSTER: String = "cluster"
        const val KIND: String = "kind"
        const val OUTCOME: String = "outcome"
        const val TARGET: String = "target"
    }
}
