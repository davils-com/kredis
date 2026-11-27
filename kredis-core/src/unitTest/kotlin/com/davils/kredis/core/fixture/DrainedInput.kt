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

package com.davils.kredis.core.fixture

import com.davils.kredis.core.internal.protocol.RespFill
import com.davils.kredis.core.internal.protocol.RespInput
import kotlinx.io.Buffer

internal class DrainedInput(bytes: ByteArray, private val chunk: Int = Int.MAX_VALUE) : RespInput {
    private var remaining: ByteArray = bytes

    override suspend fun fill(buffer: Buffer): RespFill {
        if (remaining.isEmpty()) return RespFill.Ended("drained")
        val size = remaining.size.coerceAtMost(chunk)
        buffer.write(source = remaining, startIndex = 0, endIndex = size)
        remaining = remaining.copyOfRange(fromIndex = size, toIndex = remaining.size)
        return RespFill.Filled
    }
}
