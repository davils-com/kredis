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
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent
import java.util.concurrent.ConcurrentLinkedQueue

public class RecordingLogger private constructor(
    override val name: LoggerName,
    private val journal: ConcurrentLinkedQueue<LoggedRecord>,
) : Logger {
    public val records: List<LoggedRecord> get() = journal.toList()

    public val messages: List<String> get() = records.map(LoggedRecord::message)

    public val text: String get() = records.joinToString(separator = "\n")

    public constructor() : this(name = LoggerName.ROOT, journal = ConcurrentLinkedQueue())

    override fun isEnabled(level: LogLevel): Boolean = true

    override fun emit(level: LogLevel, event: LogEvent) {
        journal += LoggedRecord(logger = name.value, level = level, event = event)
    }

    override fun child(name: String): Logger = RecordingLogger(name = this.name.child(name), journal = journal)

    public fun failuresIn(loop: String): List<LoggedRecord> =
        records.filter { record -> record.level == LogLevel.Error && record.fields["loop"] == loop }
}
