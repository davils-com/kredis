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

package com.davils.kredis.core.telemetry

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.ViolationCodes
import kotlin.time.Clock
import kotlin.time.TimeSource

/**
 * The telemetry of a client as [TelemetryBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TelemetryConfiguration internal constructor(builder: TelemetryBuilder) : Validatable {
    /**
     * The registry of the meters, or `null`.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry? = builder.meters

    /**
     * The tracer.
     *
     * @since 1.0.0
     */
    public val tracer: Tracer = builder.tracer

    /**
     * The bus of the events, or `null`.
     *
     * @since 1.0.0
     */
    public val events: EventBus? = builder.events

    /**
     * Whether failures carry escaped diagnostics.
     *
     * @since 1.0.0
     */
    public val isDiagnosticsEnabled: Boolean = builder.isDiagnosticsEnabled

    /**
     * The clock.
     *
     * @since 1.0.0
     */
    public val clock: Clock = builder.clock

    /**
     * The source of time.
     *
     * @since 1.0.0
     */
    public val timeSource: TimeSource.WithComparableMarks = builder.timeSource

    override fun ValidationScope.validate() {
        if (!isDiagnosticsEnabled) return
        warn(
            ::isDiagnosticsEnabled,
            "lets failures carry texts of the server that may repeat arguments",
            ViolationCodes.DIAGNOSTICS_ENABLED,
        )
    }

    override fun toString(): String = "TelemetryConfiguration(meters=${meters != null}, events=${events != null}, " +
        "isDiagnosticsEnabled=$isDiagnosticsEnabled)"
}
