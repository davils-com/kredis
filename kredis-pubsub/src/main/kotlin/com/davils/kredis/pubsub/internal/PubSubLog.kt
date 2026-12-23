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

package com.davils.kredis.pubsub.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kredis.core.Reporter
import com.davils.kredis.pubsub.PubSubEvent

private const val CLIENT: String = "client"
private const val FAILURE: String = "failure"

internal class PubSubLog(private val reporter: Reporter) {
    fun write(event: PubSubEvent) {
        when (event) {
            is PubSubEvent.Subscribed -> subscribed(event)
            is PubSubEvent.ConnectFailed -> connectFailed(event)
            is PubSubEvent.ConnectionLost -> connectionLost(event)
            is PubSubEvent.Unsupported -> unsupported(event)
            is PubSubEvent.Closed -> closed(event)
        }
    }

    private fun subscribed(event: PubSubEvent.Subscribed) {
        reporter.write(LogLevel.Info) {
            field(name = CLIENT, value = event.client)
            field(name = "topics", value = event.topics)
            field(name = "resubscribed", value = event.isResubscribed)
            "The subscriptions to Redis are active"
        }
    }

    private fun connectFailed(event: PubSubEvent.ConnectFailed) {
        reporter.write(LogLevel.Warn) {
            field(name = CLIENT, value = event.client)
            field(name = FAILURE, value = event.failure.toString())
            "The connection of the subscriptions could not be opened"
        }
    }

    private fun connectionLost(event: PubSubEvent.ConnectionLost) {
        reporter.write(LogLevel.Warn) {
            field(name = CLIENT, value = event.client)
            field(name = FAILURE, value = event.failure?.toString())
            "The connection of the subscriptions broke"
        }
    }

    private fun unsupported(event: PubSubEvent.Unsupported) {
        reporter.write(LogLevel.Warn) {
            field(name = CLIENT, value = event.client)
            field(name = "protocol", value = event.protocol?.toString())
            "The server cannot carry the subscriptions"
        }
    }

    private fun closed(event: PubSubEvent.Closed) {
        reporter.write(LogLevel.Info) {
            field(name = CLIENT, value = event.client)
            "The subscriptions to Redis were closed"
        }
    }
}
