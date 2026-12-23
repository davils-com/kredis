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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
import com.davils.kredis.pubsub.PubSub
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Describes [Locks]: where their keys live, how long a lease lasts, how often it is renewed, how a waiting caller
 * asks again and where they report what they do. No report carries the name of a lock.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class LocksBuilder internal constructor() : ValidatingBuilder<LocksConfiguration>() {
    override val subject: String get() = "locks"

    /**
     * The prefix of every key of the locks; `kredis:lock:` by default. 1 to
     * [com.davils.kredis.patterns.Limits.MAX_PREFIX_LENGTH] characters without braces.
     *
     * @since 1.0.0
     */
    public var prefix: String = DEFAULT_PREFIX
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a lease lasts unless it is renewed; 30 seconds by default.
     *
     * @since 1.0.0
     */
    public var leaseTime: Duration = DEFAULT_LEASE_TIME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the watchdog renews a lease while its block runs, shorter than the validity of the lease, [leaseTime]
     * less 1 % and 2 milliseconds; `null`, the default, for a third of [leaseTime].
     *
     * The watchdog counts a lease from the moment the request that took or renewed it was sent and gives it up once
     * its validity passed without a confirmed renewal: it cancels the block of [Locks.withLock] and ends a leadership
     * even while a renewal is still unanswered, so two owners never act on one lock at the same time by the clocks
     * of the process. Keep the renewal plus the command timeout of the client below the validity; otherwise a slow
     * answer of Redis costs the lease although it was renewed in time.
     *
     * @since 1.0.0
     */
    public var renewal: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a waiting caller pauses at most before it asks for a lock again; one second by default. A release
     * heard through [pubSub] ends the pause early.
     *
     * @since 1.0.0
     */
    public var retryInterval: Duration = DEFAULT_RETRY_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The Pub/Sub a waiting caller hears releases through, so it asks again at once; `null`, the default, to ask
     * only after [retryInterval].
     *
     * @since 1.0.0
     */
    public var pubSub: PubSub? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The source of time waits and the watchdog are measured with; the monotonic source by default.
     *
     * @since 1.0.0
     */
    public var timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the locks are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus the events of the locks are published on, or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the locks write to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.patterns`: a change of the leadership at `Info`, a lost lease and a failed renewal at `Warn`. A record
     * names [prefix], never a lock, and needs no event bus. A logger must not block; one that throws never breaks a
     * lock.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): LocksConfiguration = LocksConfiguration(this)

    /**
     * The defaults of locks.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The prefix of the keys unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PREFIX: String = "kredis:lock:"

        /**
         * How long a lease lasts unless another lease time is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEASE_TIME: Duration = 30.seconds

        /**
         * How long a waiting caller pauses at most unless another interval is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_RETRY_INTERVAL: Duration = 1.seconds
    }
}
