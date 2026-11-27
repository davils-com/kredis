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

package com.davils.kredis.pubsub.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.UpDownCounter
import com.davils.kollect.core.orThrow

internal class Meters(private val registry: MeterRegistry) {
    val messages: Family<Counter> = counted(MESSAGES) {
        description = "The messages of Pub/Sub that were handed to a subscriber."
        labelKeys(CLIENT)
    }

    val dropped: Family<Counter> = counted(DROPPED) {
        description = "The messages of Pub/Sub that were dropped because a subscriber fell behind."
        labelKeys(CLIENT)
    }

    val reconnects: Family<Counter> = counted(RECONNECTS) {
        description = "The times the subscriber connection was opened again after it broke."
        labelKeys(CLIENT)
    }

    val subscribers: Family<UpDownCounter> = gauged(SUBSCRIBERS) {
        description = "The flows that are subscribed."
        labelKeys(CLIENT)
    }

    private fun counted(name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    private fun gauged(name: String, configure: FamilyBuilder.() -> Unit): Family<UpDownCounter> {
        val registration = registry.upDownCounter(name, configure)
        return registration.orThrow()
    }

    companion object {
        const val MESSAGES: String = "kredis.pubsub.messages"
        const val DROPPED: String = "kredis.pubsub.messages.dropped"
        const val RECONNECTS: String = "kredis.pubsub.reconnects"
        const val SUBSCRIBERS: String = "kredis.pubsub.subscribers"
        const val CLIENT: String = "client"
    }
}
