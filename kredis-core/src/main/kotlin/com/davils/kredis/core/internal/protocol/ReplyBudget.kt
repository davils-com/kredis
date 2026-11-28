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

package com.davils.kredis.core.internal.protocol

import com.davils.kredis.core.reply.ReplyLimits

internal class ReplyBudget(private val limits: ReplyLimits) {
    private var elements: Long = 0L

    private var bytes: Long = 0L

    val spent: Long get() = bytes

    fun reset() {
        elements = 0L
        bytes = 0L
    }

    fun elements(count: Int): String? {
        elements += count
        if (elements <= limits.maxElements) return null
        return "the reply holds more than ${limits.maxElements} elements"
    }

    fun bytes(count: Long): String? {
        bytes += count
        if (bytes <= limits.maxReplyBytes) return null
        return "the reply is larger than ${limits.maxReplyBytes} bytes"
    }
}
