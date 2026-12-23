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

package com.davils.kredis.cluster.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kredis.cluster.ClusterEvent
import com.davils.kredis.core.Reporter

private const val CLUSTER: String = "cluster"
private const val SLOT: String = "slot"

internal class ClusterLog(private val reporter: Reporter) {
    fun write(event: ClusterEvent) {
        when (event) {
            is ClusterEvent.Refreshed -> refreshed(event)
            is ClusterEvent.RefreshFailed -> refreshFailed(event)
            is ClusterEvent.Moved -> moved(event)
            is ClusterEvent.RedirectRefused -> redirectRefused(event)
            is ClusterEvent.RedirectsExhausted -> redirectsExhausted(event)
            is ClusterEvent.Closed -> closed(event)
        }
    }

    private fun refreshed(event: ClusterEvent.Refreshed) {
        reporter.write(LogLevel.Debug) {
            field(name = CLUSTER, value = event.cluster)
            field(name = "shards", value = event.shards)
            field(name = "nodes", value = event.nodes)
            "The topology of a Redis cluster was read"
        }
    }

    private fun refreshFailed(event: ClusterEvent.RefreshFailed) {
        reporter.write(LogLevel.Warn) {
            field(name = CLUSTER, value = event.cluster)
            field(name = "failure", value = event.failure.toString())
            "The topology of a Redis cluster could not be read"
        }
    }

    private fun moved(event: ClusterEvent.Moved) {
        reporter.write(LogLevel.Debug) {
            field(name = CLUSTER, value = event.cluster)
            field(name = SLOT, value = event.slot)
            field(name = "node", value = event.node.toString())
            "A slot of a Redis cluster moved to another node"
        }
    }

    private fun redirectRefused(event: ClusterEvent.RedirectRefused) {
        reporter.write(LogLevel.Warn) {
            field(name = CLUSTER, value = event.cluster)
            field(name = SLOT, value = event.slot)
            "A redirect to a node outside the known topology was refused"
        }
    }

    private fun redirectsExhausted(event: ClusterEvent.RedirectsExhausted) {
        reporter.write(LogLevel.Warn) {
            field(name = CLUSTER, value = event.cluster)
            field(name = SLOT, value = event.slot)
            "A command was redirected too often and gave up"
        }
    }

    private fun closed(event: ClusterEvent.Closed) {
        reporter.write(LogLevel.Info) {
            field(name = CLUSTER, value = event.cluster)
            "A client of a Redis cluster was closed"
        }
    }
}
