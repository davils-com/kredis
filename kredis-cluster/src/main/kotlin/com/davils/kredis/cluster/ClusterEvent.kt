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

package com.davils.kredis.cluster

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure

private const val HASH_FACTOR: Int = 31

/**
 * What happened to a [Cluster], published on the bus of its configuration under [TOPIC] while the topic has
 * consumers. An event names the cluster, slots and nodes, never a key, a value or the text of a server message.
 *
 * @since 1.0.0
 */
public sealed interface ClusterEvent : Event {
    /**
     * The name of the cluster.
     *
     * @since 1.0.0
     */
    public val cluster: String

    /**
     * The topology was read from `CLUSTER SHARDS`.
     *
     * @property cluster the name of the cluster.
     * @property shards how many shards it has.
     * @property nodes how many nodes it has.
     * @since 1.0.0
     */
    public class Refreshed(override val cluster: String, public val shards: Int, public val nodes: Int) :
        ClusterEvent {
        override fun equals(other: Any?): Boolean =
            other is Refreshed && other.cluster == cluster && other.shards == shards && other.nodes == nodes

        override fun hashCode(): Int = listOf(cluster, shards, nodes).hashCode()

        override fun toString(): String = "Refreshed(cluster=$cluster, shards=$shards, nodes=$nodes)"
    }

    /**
     * No node could be asked for the topology; the previous topology stays.
     *
     * @property cluster the name of the cluster.
     * @property failure the failure of the last node that was asked.
     * @since 1.0.0
     */
    public class RefreshFailed(override val cluster: String, public val failure: ClientFailure) : ClusterEvent {
        override fun equals(other: Any?): Boolean =
            other is RefreshFailed && other.cluster == cluster && other.failure == failure

        override fun hashCode(): Int = cluster.hashCode() * HASH_FACTOR + failure.hashCode()

        override fun toString(): String = "RefreshFailed(cluster=$cluster, failure=$failure)"
    }

    /**
     * A slot moved to another node, as a `MOVED` redirect said.
     *
     * @property cluster the name of the cluster.
     * @property slot the slot.
     * @property node the node that serves it now.
     * @since 1.0.0
     */
    public class Moved(override val cluster: String, public val slot: Int, public val node: ServerAddress) :
        ClusterEvent {
        override fun equals(other: Any?): Boolean =
            other is Moved && other.cluster == cluster && other.slot == slot && other.node == node

        override fun hashCode(): Int = listOf(cluster, slot, node).hashCode()

        override fun toString(): String = "Moved(cluster=$cluster, slot=$slot, node=$node)"
    }

    /**
     * A redirect named a node that is neither in the known topology nor mapped by the address map, even after a
     * refresh, so it was not followed.
     *
     * @property cluster the name of the cluster.
     * @property slot the slot of the redirect.
     * @since 1.0.0
     */
    public class RedirectRefused(override val cluster: String, public val slot: Int) : ClusterEvent {
        override fun equals(other: Any?): Boolean =
            other is RedirectRefused && other.cluster == cluster && other.slot == slot

        override fun hashCode(): Int = cluster.hashCode() * HASH_FACTOR + slot

        override fun toString(): String = "RedirectRefused(cluster=$cluster, slot=$slot)"
    }

    /**
     * A command was redirected more often than the configuration allows and failed.
     *
     * @property cluster the name of the cluster.
     * @property slot the slot of the last redirect.
     * @since 1.0.0
     */
    public class RedirectsExhausted(override val cluster: String, public val slot: Int) : ClusterEvent {
        override fun equals(other: Any?): Boolean =
            other is RedirectsExhausted && other.cluster == cluster && other.slot == slot

        override fun hashCode(): Int = cluster.hashCode() * HASH_FACTOR + slot

        override fun toString(): String = "RedirectsExhausted(cluster=$cluster, slot=$slot)"
    }

    /**
     * The cluster was closed.
     *
     * @property cluster the name of the cluster.
     * @since 1.0.0
     */
    public class Closed(override val cluster: String) : ClusterEvent {
        override fun equals(other: Any?): Boolean = other is Closed && other.cluster == cluster

        override fun hashCode(): Int = cluster.hashCode()

        override fun toString(): String = "Closed(cluster=$cluster)"
    }

    /**
     * The topic of the events of every cluster.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the events of every cluster are published under.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<ClusterEvent> = TopicKey("kredis.cluster")
    }
}
