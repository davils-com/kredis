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

package com.davils.kredis.patterns.idempotency

import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Describes an [IdempotencyStore]: where its keys live, how long a claim and a result last and where it reports what
 * it does. No report carries a key or a value.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class IdempotencyBuilder internal constructor() : ValidatingBuilder<IdempotencyConfiguration>() {
    override val subject: String get() = "idempotency store"

    /**
     * The prefix of every key of the store; `kredis:idempotency:` by default. 1 to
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
     * How long a claim holds a request before another caller may claim it; 30 seconds by default. It must outlast
     * the work of the request.
     *
     * @since 1.0.0
     */
    public var lease: Duration = DEFAULT_LEASE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the result of a completed request is kept and replayed; one day by default.
     *
     * @since 1.0.0
     */
    public var retention: Duration = DEFAULT_RETENTION
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The registry the meters of the store are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus the events of the store are published on, or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the store writes to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.patterns`: a result that could not be stored at `Warn`. A record names [prefix], never a key or a value,
     * and needs no event bus. A logger must not block; one that throws never breaks the store.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): IdempotencyConfiguration = IdempotencyConfiguration(this)

    /**
     * The defaults of an idempotency store.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The prefix of the keys unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PREFIX: String = "kredis:idempotency:"

        /**
         * How long a claim lasts unless another lease is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEASE: Duration = 30.seconds

        /**
         * How long a result is kept unless another retention is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_RETENTION: Duration = 1.days
    }
}
