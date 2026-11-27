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

package com.davils.kredis.sentinel.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.orThrow

internal class Meters(private val registry: MeterRegistry) {
    val resolutions: Family<Counter> = counted(RESOLUTIONS) {
        description = "The lookups of the primary through the sentinels, by outcome."
        labelKeys(SENTINEL, OUTCOME)
    }

    val failovers: Family<Counter> = counted(FAILOVERS) {
        description = "The times the client began to follow another primary."
        labelKeys(SENTINEL)
    }

    val notifications: Family<Counter> = counted(NOTIFICATIONS) {
        description = "The failovers the sentinels announced with +switch-master."
        labelKeys(SENTINEL)
    }

    private fun counted(name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    companion object {
        const val RESOLUTIONS: String = "kredis.sentinel.resolutions"
        const val FAILOVERS: String = "kredis.sentinel.failovers"
        const val NOTIFICATIONS: String = "kredis.sentinel.notifications"
        const val SENTINEL: String = "sentinel"
        const val OUTCOME: String = "outcome"
    }
}
