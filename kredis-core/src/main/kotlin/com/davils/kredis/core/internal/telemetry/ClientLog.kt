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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.core.internal.telemetry

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.telemetry.ClientEvent

private const val CLIENT: String = "client"
private const val NODE: String = "node"
private const val CONNECTION: String = "connection"
private const val FAILURE: String = "failure"

internal class ClientLog(private val reporter: Reporter) {
    fun write(event: ClientEvent) {
        when (event) {
            is ClientEvent.Connected -> connected(event)
            is ClientEvent.ConnectFailed -> connectFailed(event)
            is ClientEvent.ConnectionLost -> lost(event)
            is ClientEvent.ReplyOrphaned -> orphaned(event)
            is ClientEvent.Reauthenticated -> reauthenticated(event)
            is ClientEvent.ReauthenticationFailed -> reauthenticationFailed(event)
            is ClientEvent.ReplicaChanged -> replicaChanged(event)
            is ClientEvent.Closed -> closed(event)
        }
    }

    private fun connected(event: ClientEvent.Connected) {
        reporter.write(LogLevel.Info) {
            field(name = CLIENT, value = event.client)
            field(name = NODE, value = event.node)
            field(name = CONNECTION, value = event.connection)
            field(name = "downgraded", value = event.isDowngraded)
            "A connection to Redis was opened"
        }
    }

    private fun connectFailed(event: ClientEvent.ConnectFailed) {
        reporter.write(LogLevel.Warn) {
            field(name = CLIENT, value = event.client)
            field(name = NODE, value = event.node)
            field(name = FAILURE, value = event.failure.toString())
            "A connection to Redis could not be opened"
        }
    }

    private fun lost(event: ClientEvent.ConnectionLost) {
        reporter.write(LogLevel.Warn) {
            field(name = CLIENT, value = event.client)
            field(name = NODE, value = event.node)
            field(name = CONNECTION, value = event.connection)
            field(name = FAILURE, value = event.failure.toString())
            "A connection to Redis broke"
        }
    }

    private fun orphaned(event: ClientEvent.ReplyOrphaned) {
        reporter.write(LogLevel.Debug) {
            field(name = CLIENT, value = event.client)
            field(name = CONNECTION, value = event.connection)
            "A reply arrived for a call that had been cancelled"
        }
    }

    private fun reauthenticated(event: ClientEvent.Reauthenticated) {
        reporter.write(LogLevel.Info) {
            field(name = CLIENT, value = event.client)
            field(name = "connections", value = event.connections)
            "The connections to Redis authenticated again"
        }
    }

    private fun reauthenticationFailed(event: ClientEvent.ReauthenticationFailed) {
        reporter.write(LogLevel.Warn) {
            field(name = CLIENT, value = event.client)
            field(name = NODE, value = event.node)
            field(name = CONNECTION, value = event.connection)
            field(name = FAILURE, value = event.failure.toString())
            "A connection to Redis could not authenticate again and keeps its identity"
        }
    }

    private fun replicaChanged(event: ClientEvent.ReplicaChanged) {
        val level = LogLevel.Info.takeIf { event.isServing } ?: LogLevel.Warn
        reporter.write(level) {
            field(name = CLIENT, value = event.client)
            field(name = NODE, value = event.node)
            field(name = "serving", value = event.isServing)
            "A replica of Redis changed whether it serves reads"
        }
    }

    private fun closed(event: ClientEvent.Closed) {
        reporter.write(LogLevel.Info) {
            field(name = CLIENT, value = event.client)
            "A client of Redis was closed"
        }
    }
}
