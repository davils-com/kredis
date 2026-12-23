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

package com.davils.kredis.patterns.lock

import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.Rules
import com.davils.kredis.patterns.internal.Rules.lasting
import com.davils.kredis.patterns.internal.Rules.prefixed
import com.davils.kredis.pubsub.PubSub
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * [Locks] as [LocksBuilder] describes them.
 *
 * @since 1.0.0
 */
public class LocksConfiguration internal constructor(builder: LocksBuilder) : Validatable {
    /**
     * The prefix of every key of the locks.
     *
     * @since 1.0.0
     */
    public val prefix: String = builder.prefix

    /**
     * How long a lease lasts unless it is renewed.
     *
     * @since 1.0.0
     */
    public val leaseTime: Duration = builder.leaseTime

    /**
     * How often the watchdog renews a lease.
     *
     * @since 1.0.0
     */
    public val renewal: Duration = builder.renewal ?: builder.leaseTime / RENEWALS_PER_LEASE

    /**
     * How long the watchdog trusts a lease after the request that took or last renewed it was sent: the lease time
     * less a margin of 1 % and 2 milliseconds for the drift between the clocks of the process and of Redis. Once it
     * passes without a confirmed renewal, the lease counts as lost, even while a renewal is still unanswered.
     *
     * @since 1.0.0
     */
    public val validity: Duration = leaseTime - leaseTime / DRIFT_DIVISOR - DRIFT_FLOOR

    /**
     * How long a waiting caller pauses at most before it asks again.
     *
     * @since 1.0.0
     */
    public val retryInterval: Duration = builder.retryInterval

    /**
     * The Pub/Sub releases are heard through, or `null`.
     *
     * @since 1.0.0
     */
    public val pubSub: PubSub? = builder.pubSub

    /**
     * The source of time.
     *
     * @since 1.0.0
     */
    public val timeSource: TimeSource.WithComparableMarks = builder.timeSource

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
     * The logger the locks writes to.
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    override fun ValidationScope.validate() {
        prefixed(::prefix, prefix)
        lasting(::leaseTime, leaseTime, ViolationCodes.INVALID_LEASE_TIME)
        lasting(::retryInterval, retryInterval, ViolationCodes.INVALID_RETRY_INTERVAL)
        if (renewal >= Rules.MINIMUM && renewal < validity) return
        fail(
            ::renewal,
            "must be at least ${Rules.MINIMUM} and shorter than the validity of the lease, $validity",
            ViolationCodes.INVALID_RENEWAL,
        )
    }

    override fun toString(): String = "LocksConfiguration(prefix=$prefix, leaseTime=$leaseTime, renewal=$renewal, " +
        "retryInterval=$retryInterval, pubSub=${pubSub != null})"

    private companion object {
        private const val RENEWALS_PER_LEASE: Int = 3

        private const val DRIFT_DIVISOR: Int = 100

        private val DRIFT_FLOOR: Duration = 2.milliseconds
    }
}
