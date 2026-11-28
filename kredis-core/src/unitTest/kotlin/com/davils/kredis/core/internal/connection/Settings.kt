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

import com.davils.kredis.core.connection.ConnectionBuilder
import com.davils.kredis.core.reply.ReplyLimits
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import kotlin.time.Duration

internal fun settingsOf(
    pushCapacity: Int = 4,
    pushBytes: Long = ConnectionBuilder.DEFAULT_PUSH_BUFFER_BYTES.toLong(),
    isListened: Boolean = true,
    limits: ReplyLimits = ReplyLimitsBuilder().build(),
    writeTimeout: Duration = ConnectionBuilder.DEFAULT_COMMAND_TIMEOUT,
): ConnectionSettings = ConnectionSettings(
    limits = limits,
    pushCapacity = pushCapacity,
    pushBytes = pushBytes,
    isListened = isListened,
    writeTimeout = writeTimeout,
)
