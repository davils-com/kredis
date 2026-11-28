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

package com.davils.kredis.core.internal.connection

import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.reply.ReplyLimits
import kotlin.time.Duration

internal data class ConnectionSettings(
    val limits: ReplyLimits,
    val pushCapacity: Int,
    val pushBytes: Long,
    val isListened: Boolean,
    val writeTimeout: Duration,
) {
    companion object {
        fun of(configuration: ClientConfiguration, isListened: Boolean): ConnectionSettings = ConnectionSettings(
            limits = configuration.limits,
            pushCapacity = configuration.connection.pushCapacity,
            pushBytes = configuration.connection.pushBufferBytes.toLong(),
            isListened = isListened,
            writeTimeout = configuration.connection.commandTimeout,
        )
    }
}
