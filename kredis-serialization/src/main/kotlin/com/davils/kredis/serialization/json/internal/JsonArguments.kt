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

package com.davils.kredis.serialization.json.internal

import com.davils.kredis.core.command.CommandBuilder
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.serialization.json.JsonCondition
import com.davils.kredis.serialization.json.JsonPath
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

internal object JsonArguments {
    fun CommandBuilder.at(key: Key, path: JsonPath) {
        key(key)
        token(path.expression)
    }

    fun <T> CommandBuilder.json(format: Json, value: T, serializer: KSerializer<T>) {
        token(format.encodeToString(serializer, value))
    }

    fun safetyOf(condition: JsonCondition): Safety {
        if (condition == JsonCondition.Always) return Safety.Idempotent
        return Safety.Unsafe
    }

    fun deletionSafetyOf(path: JsonPath): Safety =
        Safety.Idempotent.takeIf { Selectors.isNamesOnly(path.expression) } ?: Safety.Unsafe

    fun trimSafetyOf(start: Long, stop: Long): Safety {
        val isFromFirst = start == 0L && (stop == -1L || stop >= 0L)
        val isToLast = start < 0L && stop == -1L
        return Safety.Idempotent.takeIf { isFromFirst || isToLast } ?: Safety.Unsafe
    }
}
