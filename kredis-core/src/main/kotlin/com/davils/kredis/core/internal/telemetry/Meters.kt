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

package com.davils.kredis.core.internal.telemetry

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.declare.HistogramBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.Gauge
import com.davils.kollect.core.meter.Timer
import com.davils.kollect.core.orThrow

internal class Meters(private val registry: MeterRegistry) {
    val commands: Family<Counter> = counted(COMMANDS) {
        description = "The commands, pipelines and transactions of a client, by operation and outcome."
        labelKeys(CLIENT, OPERATION, OUTCOME)
    }

    val duration: Family<Timer> = timed(DURATION) {
        description = "How long the commands, pipelines and transactions of a client took, by outcome."
        labelKeys(CLIENT, OUTCOME)
    }

    val connects: Family<Timer> = timed(CONNECT) {
        description = "How long opening a connection took, with its handshake, by node and outcome."
        labelKeys(CLIENT, NODE, OUTCOME)
    }

    val lost: Family<Counter> = counted(LOST) {
        description = "The connections that broke."
        labelKeys(CLIENT, NODE)
    }

    val orphaned: Family<Counter> = counted(ORPHANED) {
        description = "The replies that arrived for calls that had been cancelled."
        labelKeys(CLIENT)
    }

    val dropped: Family<Counter> = counted(DROPPED) {
        description = "The push messages that were dropped because nobody read them in time."
        labelKeys(CLIENT)
    }

    val reauthenticationsFailed: Family<Counter> = counted(REAUTHENTICATIONS_FAILED) {
        description = "The running connections that could not authenticate again with fresh credentials."
        labelKeys(CLIENT, NODE)
    }

    val connections: Family<Gauge> = gauged(CONNECTIONS) {
        description = "The connections of a client, by state."
        labelKeys(CLIENT, STATE)
    }

    private fun counted(name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    private fun gauged(name: String, configure: FamilyBuilder.() -> Unit): Family<Gauge> {
        val registration = registry.gauge(name, configure)
        return registration.orThrow()
    }

    private fun timed(name: String, configure: HistogramBuilder.() -> Unit): Family<Timer> {
        val registration = registry.timer(name, configure)
        return registration.orThrow()
    }

    companion object {
        const val COMMANDS: String = "kredis.commands"
        const val DURATION: String = "kredis.command.duration"
        const val CONNECT: String = "kredis.connection.open.duration"
        const val LOST: String = "kredis.connections.lost"
        const val ORPHANED: String = "kredis.replies.orphaned"
        const val DROPPED: String = "kredis.pushes.dropped"
        const val REAUTHENTICATIONS_FAILED: String = "kredis.reauthentications.failed"
        const val CONNECTIONS: String = "kredis.connections"
        const val CLIENT: String = "client"
        const val OPERATION: String = "operation"
        const val OUTCOME: String = "outcome"
        const val NODE: String = "node"
        const val STATE: String = "state"
    }
}
