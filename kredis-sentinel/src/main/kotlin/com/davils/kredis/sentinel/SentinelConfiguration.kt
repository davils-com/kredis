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
 * The configuration of a [Sentinel] as [SentinelBuilder] describes it.
 *
 * @since 1.0.0
 */
public class SentinelConfiguration internal constructor(builder: SentinelBuilder) : Validatable {
    private val named: List<Pair<Host?, Port>> =
        builder.sentinels.map { (host, port) -> Host.parseOrNull(host) to port }

    private val declaredSentinels: List<Pair<Host?, Port>> get() = named

    internal val node: ClientBuilder.() -> Unit = builder.node

    internal val sentinelNode: ClientBuilder.() -> Unit = builder.sentinelNode

    internal val acceptance: (ServerAddress) -> Boolean = builder.acceptance

    /**
     * The name.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * The name under which the sentinels monitor the primary.
     *
     * @since 1.0.0
     */
    public val master: String = builder.master

    /**
     * The sentinels, in the order they were named.
     *
     * @since 1.0.0
     */
    public val sentinels: List<ServerAddress> =
        named.mapNotNull { (host, port) -> host?.let { found -> ServerAddress(found, port) } }.immutableList()

    /**
     * How often the primary is looked up again.
     *
     * @since 1.0.0
     */
    public val refreshInterval: Duration = builder.refreshInterval

    /**
     * Where read-only commands run.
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
     * The logger the client writes to.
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
        if (name.length > SentinelBuilder.MAX_NAME_LENGTH || InstanceName.ofOrNull(name) == null) {
            fail(::name, "must be 1 to ${SentinelBuilder.MAX_NAME_LENGTH} $NAME_RULE", ViolationCodes.INVALID_NAME)
        }
        if (!isMaster(master)) fail(::master, MASTER_RULE, ViolationCodes.INVALID_MASTER)
        if (named.size !in 1..SentinelBuilder.MAX_SENTINELS) {
            fail(::sentinels, SENTINELS_RULE, ViolationCodes.MISSING_SENTINELS)
        }
        each(::declaredSentinels, declaredSentinels) { (host, port) ->
            if (host == null || port == Port.MIN) fail(INVALID_SENTINEL, ViolationCodes.INVALID_SENTINEL)
        }
        if (sentinels.distinct().size != sentinels.size) {
            fail(::sentinels, "must not name a sentinel twice", ViolationCodes.INVALID_SENTINEL)
        }
        if (refreshInterval.isPositive() && refreshInterval.isFinite()) return
        fail(::refreshInterval, "must be positive and finite", ViolationCodes.INVALID_DURATION)
    }

    override fun toString(): String = "SentinelConfiguration(name=$name, sentinels=${sentinels.size}, " +
        "refreshInterval=$refreshInterval, readFrom=$readFrom, meters=${meters != null}, events=${events != null})"

    private companion object {
        private const val FIRST_CHARACTER: Char = '!'
        private const val LAST_CHARACTER: Char = '~'
        private const val NAME_RULE: String = "lower case letters, digits, hyphens and underscores in parts joined " +
            "by dots, each part starting with a letter"
        private const val MASTER_RULE: String =
            "must be 1 to ${SentinelBuilder.MAX_MASTER_LENGTH} printable ASCII characters without spaces"
        private const val SENTINELS_RULE: String = "must name 1 to ${SentinelBuilder.MAX_SENTINELS} sentinels"
        private const val INVALID_SENTINEL: String = "must be a host name or an IP address with a port other than 0"

        private fun isMaster(master: String): Boolean = master.length in 1..SentinelBuilder.MAX_MASTER_LENGTH &&
            master.all { character -> character in FIRST_CHARACTER..LAST_CHARACTER }
    }
}
