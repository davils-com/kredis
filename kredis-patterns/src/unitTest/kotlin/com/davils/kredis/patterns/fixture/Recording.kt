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

package com.davils.kredis.patterns.fixture

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kredis.patterns.PatternEvent
import kotlinx.coroutines.CoroutineScope

class Recording(scope: CoroutineScope) {
    val recorder: EventRecorder<PatternEvent> = EventRecorder()

    val bus: EventBus = testEventBus(scope) { topic(PatternEvent.TOPIC) }

    val meters: MeterRegistry = meterRegistry()

    init {
        bus[PatternEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
    }

    suspend fun events(count: Int): List<PatternEvent> = recorder.awaitCount(count).map { envelope -> envelope.payload }

    fun counted(series: String): Long {
        val labels = series.split(SEPARATOR)
        val snapshot = meters.snapshot()
        val families = snapshot.families.filter { family -> family.descriptor.name.value == OPERATIONS }
        val points = families.flatMap { family -> family.points }
        val sums = points.filterIsInstance<SumPoint>()
        val matching = sums.filter { found -> found.labels.values == labels }
        return matching.sumOf { found -> found.value.toLong() }
    }

    fun leaders(): Double {
        val snapshot = meters.snapshot()
        val families = snapshot.families.filter { family -> family.descriptor.name.value == LEADERS }
        val points = families.flatMap { family -> family.points }
        return points.filterIsInstance<SumPoint>().sumOf { found -> found.value }
    }

    private companion object {
        private const val SEPARATOR: String = ":"
        private const val OPERATIONS: String = "kredis.patterns.operations"
        private const val LEADERS: String = "kredis.patterns.leaders"
    }
}
