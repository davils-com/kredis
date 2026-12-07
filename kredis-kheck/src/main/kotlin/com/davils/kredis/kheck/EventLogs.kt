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

package com.davils.kredis.kheck

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.pubsub.PubSubEvent

/**
 * Writes the events of Kredis as log records: a constant message and the client, the node, the connection and the
 * kind of a failure as fields, never a key, a value, a payload or a secret. Lifecycle changes are logged on `Info`,
 * failures on `Warn` and reply bookkeeping on `Debug`.
 *
 * @since 1.0.0
 */
public object EventLogs {
    private const val CLIENT: String = "client"
    private const val NODE: String = "node"
    private const val CONNECTION: String = "connection"
    private const val FAILURE: String = "failure"

    /**
     * Writes [event] to [logger].
     *
     * @param event the event of a client.
     * @param logger the logger.
     * @since 1.0.0
     */
    public fun log(event: ClientEvent, logger: Logger) {
        when (event) {
            is ClientEvent.Connected -> logger.log(LogLevel.Info) {
                field(name = CLIENT, value = event.client)
                field(name = NODE, value = event.node)
                field(name = CONNECTION, value = event.connection)
                field(name = "downgraded", value = event.isDowngraded)
                "A connection to Redis was opened"
            }

            is ClientEvent.ConnectFailed -> logger.log(LogLevel.Warn) {
                field(name = CLIENT, value = event.client)
                field(name = NODE, value = event.node)
                field(name = FAILURE, value = event.failure.toString())
                "A connection to Redis could not be opened"
            }

            is ClientEvent.ConnectionLost -> logger.log(LogLevel.Warn) {
                field(name = CLIENT, value = event.client)
                field(name = NODE, value = event.node)
                field(name = CONNECTION, value = event.connection)
                field(name = FAILURE, value = event.failure.toString())
                "A connection to Redis broke"
            }

            is ClientEvent.ReplyOrphaned -> logger.log(LogLevel.Debug) {
                field(name = CLIENT, value = event.client)
                field(name = CONNECTION, value = event.connection)
                "A reply arrived for a call that had been cancelled"
            }

            is ClientEvent.Reauthenticated -> logger.log(LogLevel.Info) {
                field(name = CLIENT, value = event.client)
                field(name = "connections", value = event.connections)
                "The connections to Redis authenticated again"
            }

            is ClientEvent.ReauthenticationFailed -> logger.log(LogLevel.Warn) {
                field(name = CLIENT, value = event.client)
                field(name = NODE, value = event.node)
                field(name = CONNECTION, value = event.connection)
                field(name = FAILURE, value = event.failure.toString())
                "A connection to Redis could not authenticate again and keeps its identity"
            }

            is ClientEvent.ReplicaChanged -> replica(event, logger)

            is ClientEvent.Closed -> logger.log(LogLevel.Info) { closed(event.client) }
        }
    }

    /**
     * Writes [event] to [logger].
     *
     * @param event the event of a Pub/Sub.
     * @param logger the logger.
     * @since 1.0.0
     */
    public fun log(event: PubSubEvent, logger: Logger) {
        when (event) {
            is PubSubEvent.Subscribed -> logger.log(LogLevel.Info) {
                field(name = CLIENT, value = event.client)
                field(name = "topics", value = event.topics)
                field(name = "resubscribed", value = event.isResubscribed)
                "The subscriptions to Redis are active"
            }

            is PubSubEvent.ConnectFailed -> logger.log(LogLevel.Warn) {
                field(name = CLIENT, value = event.client)
                field(name = FAILURE, value = event.failure.toString())
                "The connection of the subscriptions could not be opened"
            }

            is PubSubEvent.ConnectionLost -> logger.log(LogLevel.Warn) {
                field(name = CLIENT, value = event.client)
                field(name = FAILURE, value = event.failure?.toString())
                "The connection of the subscriptions broke"
            }

            is PubSubEvent.Unsupported -> logger.log(LogLevel.Warn) {
                field(name = CLIENT, value = event.client)
                field(name = "protocol", value = event.protocol?.toString())
                "The server cannot carry the subscriptions"
            }

            is PubSubEvent.Closed -> logger.log(LogLevel.Info) { closed(event.client) }
        }
    }

    private fun replica(event: ClientEvent.ReplicaChanged, logger: Logger) {
        val level = LogLevel.Info.takeIf { event.isServing } ?: LogLevel.Warn
        logger.log(level) {
            field(name = CLIENT, value = event.client)
            field(name = NODE, value = event.node)
            field(name = "serving", value = event.isServing)
            "A replica of Redis changed whether it serves reads"
        }
    }

    private fun LogEventBuilder.closed(client: String): String {
        field(name = CLIENT, value = client)
        return "A client of Redis was closed"
    }
}
