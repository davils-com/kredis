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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.Rules.lasting
import com.davils.kredis.patterns.internal.Rules.prefixed
import kotlin.time.Duration

/**
 * An [IdempotencyStore] as [IdempotencyBuilder] describes it.
 *
 * @since 1.0.0
 */
public class IdempotencyConfiguration internal constructor(builder: IdempotencyBuilder) : Validatable {
    /**
     * The prefix of every key of the store.
     *
     * @since 1.0.0
     */
    public val prefix: String = builder.prefix

    /**
     * How long a claim holds a request.
     *
     * @since 1.0.0
     */
    public val lease: Duration = builder.lease

    /**
     * How long the result of a completed request is kept.
     *
     * @since 1.0.0
     */
    public val retention: Duration = builder.retention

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
     * The logger the store writes to.
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    override fun ValidationScope.validate() {
        prefixed(::prefix, prefix)
        lasting(::lease, lease, ViolationCodes.INVALID_LEASE_TIME)
        lasting(::retention, retention, ViolationCodes.INVALID_RETENTION)
    }

    override fun toString(): String = "IdempotencyConfiguration(prefix=$prefix, lease=$lease, retention=$retention)"
}
