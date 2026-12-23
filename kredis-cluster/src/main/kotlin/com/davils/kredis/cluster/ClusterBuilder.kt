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

package com.davils.kredis.cluster

import com.davils.knot.failure.FailureHandler
import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.endpoint.AddressMapBuilder
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.replica.ReadFrom
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Describes a cluster: its name, the seeds the topology is first asked of, the client every node gets, how often the
 * topology is refreshed, how many redirects a command follows, where reads run, how announced addresses are mapped
 * and where it reports what it does. Every problem of the description is reported at once when the cluster is built.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ClusterBuilder internal constructor() : ValidatingBuilder<ClusterConfiguration>() {
    override val subject: String get() = "cluster"

    internal val seeds: MutableList<Pair<String, Port>> = mutableListOf()

    internal var node: ClientBuilder.() -> Unit = {}

    /**
     * The name of the cluster in meters and events; the client of every node is named after it. 1 to
     * [MAX_NAME_LENGTH] lower case letters, digits, hyphens and underscores in parts joined by dots, each part starting
     * with a letter; `cluster` by default.
     *
     * @since 1.0.0
     */
    public var name: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the topology is read again from `CLUSTER SHARDS`, positive and finite; 30 seconds by default. A
     * redirect and a slot without an owner refresh it at once besides.
     *
     * @since 1.0.0
     */
    public var refreshInterval: Duration = DEFAULT_REFRESH_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The least time between two refreshes that a redirect, a slot without an owner or a node that could not be
     * reached ask for, from zero to [refreshInterval]; [DEFAULT_MIN_REFRESH_INTERVAL] by default. Requests within it
     * are gathered into one refresh at its end, so a burst of failures never reads `CLUSTER SHARDS` back to back.
     *
     * @since 1.0.0
     */
    public var minRefreshInterval: Duration = DEFAULT_MIN_REFRESH_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long one refresh may take in all, over every node it asks, positive and finite;
     * [DEFAULT_REFRESH_TIMEOUT] by default. A refresh past it fails with a `ClientFailure.Timeout` and keeps the
     * previous topology, so a topology of unreachable nodes cannot hold the refresh for longer.
     *
     * @since 1.0.0
     */
    public var refreshTimeout: Duration = DEFAULT_REFRESH_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many `MOVED` and `ASK` redirects one command follows, from 1 to [MAX_REDIRECTS]; [DEFAULT_MAX_REDIRECTS] by
     * default. A command that is redirected once more fails with the last redirect.
     *
     * @since 1.0.0
     */
    public var maxRedirects: Int = DEFAULT_MAX_REDIRECTS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Where read-only commands with keys run: on the primary of their slot, the default, or on a healthy replica of
     * it, which may lag behind the primary. A replica is read through a client of its own, built from the template of
     * [node] with `READONLY` in the setup of every connection, so its pool, resilience and timeouts apply.
     *
     * @since 1.0.0
     */
    public var readFrom: ReadFrom = ReadFrom.Primary
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the addresses the cluster announces are mapped to the addresses the client connects to; nothing is mapped by
     * default. Seeds are never mapped.
     *
     * @since 1.0.0
     */
    public var addressMap: AddressMap = AddressMap.Identity
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the cluster are registered with, or `null` for no meters, the default. The clients
     * of the nodes report through their own telemetry, which [node] configures.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus [ClusterEvent]s are published on under [ClusterEvent.TOPIC], or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the cluster writes to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.cluster`: the close at `Info`, topologies and redirects at `Debug`, refused redirects and failed
     * refreshes at `Warn` and unexpected failures of the background work at `Error`. A record never names a key and
     * needs no event bus. The client of every node uses it as well unless [node] sets another one. A logger must not
     * block; one that throws never breaks the cluster.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The failure handler of Knot that receives the unexpected failures of the discovery of the topology, from the
     * origin `redis-cluster-discovery`, or `null` to only log them, the default. An address map that throws counts as
     * one. An expected failure stays an `Outcome` and never goes there. The handler gets the exception as it was
     * thrown, whose message may hold what foreign code put into it. The client of every node uses it as well unless
     * [node] sets another one. The cluster never closes the handler.
     *
     * @since 2.0.0
     */
    public var failures: FailureHandler? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a seed, a node the topology is asked of while no topology is known; at most [MAX_SEEDS]. A seed is
     * connected to as it is named, without the address map.
     *
     * @param host the host name or IP address.
     * @param port the port; [ServerAddress.DEFAULT_PORT] by default.
     * @since 1.0.0
     */
    public fun seed(host: String, port: Port = ServerAddress.DEFAULT_PORT) {
        checkOpen()
        seeds += host to port
    }

    /**
     * Describes the client of every node: TLS, credentials, connections, pool, resilience, limits and telemetry. The
     * cluster sets the endpoint and the name of each client, so [configure] must not configure the endpoint or the
     * replicas of the client; building the cluster fails when it does or when the client is invalid.
     *
     * @param configure the client of a node.
     * @since 1.0.0
     */
    public fun node(configure: ClientBuilder.() -> Unit) {
        checkOpen()
        node = configure
    }

    /**
     * Maps announced addresses through fixed entries, replacing [addressMap].
     *
     * @param configure the entries.
     * @since 1.0.0
     */
    public fun addressMap(configure: AddressMapBuilder.() -> Unit) {
        addressMap = nested(AddressMapBuilder(), ClusterConfiguration::addressMap, configure) ?: return
    }

    override fun assemble(): ClusterConfiguration = ClusterConfiguration(this)

    /**
     * The defaults and limits of a cluster.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of a cluster unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "cluster"

        /**
         * The longest name of a cluster, which leaves room for the names of the clients of its nodes.
         *
         * @since 1.0.0
         */
        public const val MAX_NAME_LENGTH: Int = 48

        /**
         * The most seeds of a cluster.
         *
         * @since 1.0.0
         */
        public const val MAX_SEEDS: Int = 64

        /**
         * How many redirects a command follows unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_REDIRECTS: Int = 5

        /**
         * The most redirects a command may be allowed to follow.
         *
         * @since 1.0.0
         */
        public const val MAX_REDIRECTS: Int = 16

        /**
         * How often the topology is refreshed unless another interval is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_REFRESH_INTERVAL: Duration = 30.seconds

        /**
         * The least time between two requested refreshes unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MIN_REFRESH_INTERVAL: Duration = 1.seconds

        /**
         * How long one refresh may take unless another limit is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_REFRESH_TIMEOUT: Duration = 10.seconds
    }
}
