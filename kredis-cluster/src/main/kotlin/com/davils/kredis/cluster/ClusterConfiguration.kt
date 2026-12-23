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
import com.davils.kontinuity.core.InstanceName
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.replica.ReadFrom
import kotlin.time.Duration

/**
 * The configuration of a [Cluster] as [ClusterBuilder] describes it.
 *
 * @since 1.0.0
 */
public class ClusterConfiguration internal constructor(builder: ClusterBuilder) : Validatable {
    private val named: List<Pair<Host?, Port>> = builder.seeds.map { (host, port) -> Host.parseOrNull(host) to port }

    private val declaredSeeds: List<Pair<Host?, Port>> get() = named

    internal val node: ClientBuilder.() -> Unit = builder.node

    /**
     * The name of the cluster.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * The seeds, in the order they were named.
     *
     * @since 1.0.0
     */
    public val seeds: List<ServerAddress> =
        named.mapNotNull { (host, port) -> host?.let { found -> ServerAddress(found, port) } }.immutableList()

    /**
     * How often the topology is refreshed.
     *
     * @since 1.0.0
     */
    public val refreshInterval: Duration = builder.refreshInterval

    /**
     * The least time between two requested refreshes.
     *
     * @since 1.0.0
     */
    public val minRefreshInterval: Duration = builder.minRefreshInterval

    /**
     * How long one refresh may take in all.
     *
     * @since 1.0.0
     */
    public val refreshTimeout: Duration = builder.refreshTimeout

    /**
     * How many redirects one command follows.
     *
     * @since 1.0.0
     */
    public val maxRedirects: Int = builder.maxRedirects

    /**
     * Where read-only commands with keys run.
     *
     * @since 1.0.0
     */
    public val readFrom: ReadFrom = builder.readFrom

    /**
     * How announced addresses are mapped.
     *
     * @since 1.0.0
     */
    public val addressMap: AddressMap = builder.addressMap

    /**
     * The registry of the meters, or `null`.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry? = builder.meters

    /**
     * The bus of the events, or `null`.
     *
     * @since 1.0.0
     */
    public val events: EventBus? = builder.events

    /**
     * The logger the cluster writes to.
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    /**
     * The handler of the unexpected failures of the background work, or `null`.
     *
     * @since 2.0.0
     */
    public val failures: FailureHandler? = builder.failures

    override fun ValidationScope.validate() {
        if (name.length > ClusterBuilder.MAX_NAME_LENGTH || InstanceName.ofOrNull(name) == null) {
            fail(::name, "must be 1 to ${ClusterBuilder.MAX_NAME_LENGTH} $NAME_RULE", ViolationCodes.INVALID_NAME)
        }
        if (named.size !in 1..ClusterBuilder.MAX_SEEDS) {
            fail(::seeds, "must name 1 to ${ClusterBuilder.MAX_SEEDS} seeds", ViolationCodes.MISSING_SEEDS)
        }
        each(::declaredSeeds, declaredSeeds) { (host, port) ->
            if (host == null || port == Port.MIN) fail(INVALID_SEED, ViolationCodes.INVALID_SEED)
        }
        if (seeds.distinct().size != seeds.size) {
            fail(
                ::seeds,
                "must not name a seed twice",
                ViolationCodes.INVALID_SEED,
            )
        }
        if (!refreshInterval.isPositive() || refreshInterval.isInfinite()) {
            fail(::refreshInterval, "must be positive and finite", ViolationCodes.INVALID_DURATION)
        }
        if (minRefreshInterval.isNegative() || minRefreshInterval > refreshInterval) {
            fail(::minRefreshInterval, "must be between zero and the refresh interval", ViolationCodes.INVALID_DURATION)
        }
        if (!refreshTimeout.isPositive() || refreshTimeout.isInfinite()) {
            fail(::refreshTimeout, "must be positive and finite", ViolationCodes.INVALID_DURATION)
        }
        if (maxRedirects in 1..ClusterBuilder.MAX_REDIRECTS) return
        fail(::maxRedirects, "must be between 1 and ${ClusterBuilder.MAX_REDIRECTS}", ViolationCodes.INVALID_REDIRECTS)
    }

    override fun toString(): String = "ClusterConfiguration(name=$name, seeds=${seeds.size}, " +
        "refreshInterval=$refreshInterval, minRefreshInterval=$minRefreshInterval, refreshTimeout=$refreshTimeout, " +
        "maxRedirects=$maxRedirects, readFrom=$readFrom, " +
        "meters=${meters != null}, events=${events != null})"

    private companion object {
        private const val NAME_RULE: String = "lower case letters, digits, hyphens and underscores in parts joined " +
            "by dots, each part starting with a letter"
        private const val INVALID_SEED: String = "must be a host name or an IP address with a port other than 0"
    }
}
