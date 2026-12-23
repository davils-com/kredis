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

package com.davils.kredis.fixture.fake

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.record.LogEvent

public class LoggedRecord(public val logger: String, public val level: LogLevel, public val event: LogEvent) {
    public val message: String get() = event.message

    public val fields: Map<String, String>
        get() = event.fields.mapValues { (_, value) -> value.toString().removeSurrounding(QUOTE) }

    override fun toString(): String = "$level $logger: $message $fields ${event.cause ?: ""}".trimEnd()

    private companion object {
        private const val QUOTE: String = "\""
    }
}
