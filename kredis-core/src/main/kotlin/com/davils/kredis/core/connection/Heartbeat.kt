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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.internal.validation.positive
import kotlin.time.Duration

/**
 * The heartbeat of a client as [HeartbeatBuilder] describes it.
 *
 * @since 1.0.0
 */
public class Heartbeat internal constructor(builder: HeartbeatBuilder) : Validatable {
    /**
     * Whether the heartbeat runs.
     *
     * @since 1.0.0
     */
    public val isEnabled: Boolean = builder.isEnabled

    /**
     * How long a connection may stay quiet before it is pinged.
     *
     * @since 1.0.0
     */
    public val interval: Duration = builder.interval

    /**
     * How long a ping may take before the connection is closed.
     *
     * @since 1.0.0
     */
    public val timeout: Duration = builder.timeout

    override fun ValidationScope.validate() {
        positive(::interval, interval)
        positive(::timeout, timeout)
    }

    override fun toString(): String = "Heartbeat(isEnabled=$isEnabled, interval=$interval, timeout=$timeout)"
}
