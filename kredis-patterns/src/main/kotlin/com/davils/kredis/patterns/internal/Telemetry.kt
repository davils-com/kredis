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

package com.davils.kredis.patterns.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.UpDownCounter
import com.davils.kollect.core.orThrow
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kredis.patterns.PatternEvent

internal class Telemetry(
    private val pattern: String,
    val source: String,
    registry: MeterRegistry?,
    bus: EventBus?,
) {
    private val operations: Family<Counter>? = registry?.run {
        val registration = counter(OPERATIONS) {
            description = "The operations of the patterns, by pattern and outcome."
            labelKeys(PATTERN, OUTCOME)
        }
        registration.orThrow()
    }

    private val leaders: Family<UpDownCounter>? = registry?.run {
        val registration = upDownCounter(LEADERS) {
            description = "The elections this process leads."
        }
        registration.orThrow()
    }

    private val emitter: Emitter<PatternEvent>? = bus?.let { present -> Emitter(present, PatternEvent.TOPIC) }

    fun counted(outcome: String) {
        operations?.run { with(pattern, outcome).increment() }
    }

    fun leading(isLeading: Boolean) {
        val leader = leaders?.meter
        if (isLeading) leader?.increment()
        if (!isLeading) leader?.decrement()
        emit { PatternEvent.LeadershipChanged(source, isLeading) }
    }

    fun emit(event: () -> PatternEvent) {
        emitter?.emit(event)
    }

    companion object {
        const val OPERATIONS: String = "kredis.patterns.operations"
        const val LEADERS: String = "kredis.patterns.leaders"
        const val LOCK: String = "lock"
        const val RATE_LIMIT: String = "rate-limit"
        const val IDEMPOTENCY: String = "idempotency"
        const val QUEUE: String = "queue"
        private const val PATTERN: String = "pattern"
        private const val OUTCOME: String = "outcome"
    }
}
