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

package com.davils.kredis.core.connection

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Decides how a client finds connections that died silently: a connection that has been quiet for [interval] is sent
 * a `PING`, and one that does not answer within [timeout] is closed.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class HeartbeatBuilder internal constructor() : ValidatingBuilder<Heartbeat>() {
    override val subject: String get() = "heartbeat"

    /**
     * Whether the heartbeat runs; on by default.
     *
     * @since 1.0.0
     */
    public var isEnabled: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection may stay quiet before it is pinged; ten seconds by default.
     *
     * @since 1.0.0
     */
    public var interval: Duration = DEFAULT_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a ping may take before the connection is closed; five seconds by default.
     *
     * @since 1.0.0
     */
    public var timeout: Duration = DEFAULT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): Heartbeat = Heartbeat(this)

    /**
     * The defaults of a heartbeat.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long a connection may stay quiet unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_INTERVAL: Duration = 10.seconds

        /**
         * How long a ping may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_TIMEOUT: Duration = 5.seconds
    }
}
