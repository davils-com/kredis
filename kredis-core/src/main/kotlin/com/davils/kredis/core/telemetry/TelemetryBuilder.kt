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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Clock
import kotlin.time.TimeSource

/**
 * Decides where a client reports what it does: the meters of kollect, the spans of a tracer and the events of a
 * konfetti bus. Every report is free of keys, values, payloads and secrets. Logging needs none of them; it is set with
 * `ClientBuilder.logger`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TelemetryBuilder internal constructor() : ValidatingBuilder<TelemetryConfiguration>() {
    override val subject: String get() = "telemetry"

    /**
     * The registry the meters of the client are registered with, or `null` for no meters, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The tracer every command, pipeline and transaction opens a span with; no tracing by default. A span names the
     * command, never its keys or values.
     *
     * @since 1.0.0
     */
    public var tracer: Tracer = Tracer.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus [ClientEvent]s are published on under [ClientEvent.TOPIC], or `null` for no events, the default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether failures carry the escaped text of the error of the server and the reason of a broken connection; off
     * by default. An error of the server can repeat the arguments of the command, so switch it on only where those
     * may be seen.
     *
     * @since 1.0.0
     */
    public var isDiagnosticsEnabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The clock the expiry of certificates is judged by; the system clock by default.
     *
     * @since 1.0.0
     */
    public var clock: Clock = Clock.System
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The source of time durations, deadlines and idle times are measured with; the monotonic source by default.
     *
     * @since 1.0.0
     */
    public var timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TelemetryConfiguration = TelemetryConfiguration(this)
}
