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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.lock.Lease
import com.davils.kredis.patterns.lock.LocksConfiguration
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.ComparableTimeMark

internal class Watchdog(
    private val lease: Lease,
    private val configuration: LocksConfiguration,
    private val telemetry: Telemetry,
) {
    suspend fun watch() {
        var confirmed = lease.acquired
        var renewal = renewedWithin(confirmed)
        while (renewal != null && isHeld(renewal.renewed, confirmed)) {
            if (renewal.renewed is Outcome.Success) confirmed = renewal.started
            renewal = renewedWithin(confirmed)
        }
        telemetry.counted(Outcomes.LOST)
        telemetry.emit { PatternEvent.LeaseLost(telemetry.source) }
    }

    private suspend fun renewedWithin(confirmed: ComparableTimeMark): Renewal? {
        val deadline = confirmed + configuration.validity
        return withTimeoutOrNull(-deadline.elapsedNow()) {
            delay(configuration.renewal)
            val started = configuration.timeSource.markNow()
            Renewal(started = started, renewed = lease.renew())
        }
    }

    private fun isHeld(renewed: Outcome<Boolean, ClientFailure>, confirmed: ComparableTimeMark): Boolean =
        when (renewed) {
            is Outcome.Success -> renewed.value
            is Outcome.Failure -> isLasting(renewed.failure, confirmed)
        }

    private fun isLasting(failure: ClientFailure, confirmed: ComparableTimeMark): Boolean {
        telemetry.emit { PatternEvent.RenewalFailed(telemetry.source, failure) }
        if (failure == ClientFailure.Closed) return false
        return confirmed.elapsedNow() + configuration.renewal < configuration.validity
    }

    private data class Renewal(val started: ComparableTimeMark, val renewed: Outcome<Boolean, ClientFailure>)
}
