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

package com.davils.kredis.sentinel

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
 * Describes a client of a primary that Redis Sentinel monitors: its name, the name of the primary, the sentinels to
 * ask, the client of the primary and its replicas, the client of the sentinels, how often the primary is looked up
 * again, where reads run, how announced addresses are mapped and where it reports what it does. Every problem of the
 * description is reported at once when the client is built.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SentinelBuilder internal constructor() : ValidatingBuilder<SentinelConfiguration>() {
    override val subject: String get() = "sentinel"

    internal val sentinels: MutableList<Pair<String, Port>> = mutableListOf()

    internal var node: ClientBuilder.() -> Unit = {}

    internal var sentinelNode: ClientBuilder.() -> Unit = {}

    internal var acceptance: (ServerAddress) -> Boolean = { true }

    /**
     * The name in meters and events; the clients of the primary and of the sentinels are named after it. 1 to
     * [MAX_NAME_LENGTH] lower case letters, digits, hyphens and underscores in parts joined by dots, each part starting
     * with a letter; `sentinel` by default.
     *
     * @since 1.0.0
     */
    public var name: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name under which the sentinels monitor the primary, 1 to [MAX_MASTER_LENGTH] printable ASCII characters
     * without spaces; `mymaster` by default. It travels as an argument of its own and is never shown in telemetry.
     *
     * @since 1.0.0
     */
    public var master: String = DEFAULT_MASTER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the sentinels are asked for the primary again, positive and finite; 30 seconds by default. A
     * `+switch-master` notification, a connection that broke and a `READONLY` answer ask at once besides.
     *
     * @since 1.0.0
     */
    public var refreshInterval: Duration = DEFAULT_REFRESH_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Where read-only commands run: on the primary, the default, or on the replicas the sentinels report as linked to
     * it, which may lag behind the primary.
     *
     * @since 1.0.0
     */
    public var readFrom: ReadFrom = ReadFrom.Primary
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the addresses the sentinels announce are mapped to the addresses the client connects to; nothing is mapped
     * by default. The sentinels named here are never mapped.
     *
     * @since 1.0.0
     */
    public var addressMap: AddressMap = AddressMap.Identity
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus [SentinelEvent]s are published on under [SentinelEvent.TOPIC], or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the client writes to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.sentinel`: the followed primary, failovers and the close at `Info`, failures at `Warn` and unexpected
     * failures of the background work at `Error`. A record names addresses, never a key, and needs no event bus. The
     * clients of the primary, of its replicas and of the sentinels use it as well unless [node] or [sentinelNode] sets
     * another one. A logger must not block; one that throws never breaks the client.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The failure handler of Knot that receives the unexpected failures of the discovery of the primary and of the
     * notifications of a failover, from the origins `redis-sentinel-discovery` and `redis-sentinel-switches`, or `null`
     * to only log them, the default. An address map or a predicate of [acceptAddress] that throws counts as one. An
     * expected failure stays an `Outcome` and never goes there. The handler gets the exception as it was thrown, whose
     * message may hold what foreign code put into it. The clients of the primary, of its replicas and of the sentinels
     * use it as well unless [node] or [sentinelNode] sets another one. The client never closes the handler.
     *
     * @since 2.0.0
     */
    public var failures: FailureHandler? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a sentinel to ask for the primary, at most [MAX_SENTINELS] together with those the sentinels name.
     *
     * @param host the host name or IP address.
     * @param port the port; [DEFAULT_PORT] by default.
     * @since 1.0.0
     */
    public fun sentinel(host: String, port: Port = DEFAULT_PORT) {
        checkOpen()
        sentinels += host to port
    }

    /**
     * Describes the client of the primary and its replicas: TLS, credentials, connections, pool, resilience, limits
     * and telemetry. The client sets the endpoint, the replicas and the name, so [configure] must not configure the
     * endpoint or the replicas; building fails when it does or when the client is invalid.
     *
     * @param configure the client of the primary.
     * @since 1.0.0
     */
    public fun node(configure: ClientBuilder.() -> Unit) {
        checkOpen()
        node = configure
    }

    /**
     * Describes the client of every sentinel, with TLS and credentials of its own, since sentinels often use other
     * ones than the primary. The client sets the endpoint and the name, so [configure] must not configure the endpoint
     * or the replicas; building fails when it does or when the client is invalid. It must speak RESP3 for the
     * notifications of a failover.
     *
     * @param configure the client of a sentinel.
     * @since 1.0.0
     */
    public fun sentinelNode(configure: ClientBuilder.() -> Unit) {
        checkOpen()
        sentinelNode = configure
    }

    /**
     * Decides which addresses that the sentinels announce the client may use, before the address map applies: the
     * primary, its replicas and the other sentinels; every address by default. An address the predicate refuses is
     * treated as if the sentinel had not named it, so a primary outside it makes the client ask the next sentinel.
     * Applications pin the networks of their servers with it. The predicate is called from the coroutines of the
     * client and must be fast and safe from many threads; one that throws refuses the address.
     *
     * @param predicate whether an announced address is accepted.
     * @since 1.0.0
     */
    public fun acceptAddress(predicate: (ServerAddress) -> Boolean) {
        checkOpen()
        acceptance = predicate
    }

    /**
     * Maps announced addresses through fixed entries, replacing [addressMap].
     *
     * @param configure the entries.
     * @since 1.0.0
     */
    public fun addressMap(configure: AddressMapBuilder.() -> Unit) {
        addressMap = nested(AddressMapBuilder(), SentinelConfiguration::addressMap, configure) ?: return
    }

    override fun assemble(): SentinelConfiguration = SentinelConfiguration(this)

    /**
     * The defaults and limits of a client of Sentinel.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "sentinel"

        /**
         * The name of the monitored primary unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MASTER: String = "mymaster"

        /**
         * The longest name, which leaves room for the names of the clients.
         *
         * @since 1.0.0
         */
        public const val MAX_NAME_LENGTH: Int = 48

        /**
         * The longest name of the monitored primary.
         *
         * @since 1.0.0
         */
        public const val MAX_MASTER_LENGTH: Int = 256

        /**
         * The most sentinels a client asks, those it learns from the sentinels included.
         *
         * @since 1.0.0
         */
        public const val MAX_SENTINELS: Int = 16

        /**
         * The port Redis Sentinel listens on by default, 26379.
         *
         * @since 1.0.0
         */
        public val DEFAULT_PORT: Port = Port(26_379)

        /**
         * How often the primary is looked up unless another interval is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_REFRESH_INTERVAL: Duration = 30.seconds
    }
}
