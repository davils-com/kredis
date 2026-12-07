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
import com.davils.konfetti.core.publish.Emitter
import com.davils.konfetti.testing.testEventBus
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.pubsub.PubSubEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi

private const val CLIENT: String = "orders"
private const val NODE: String = "cache:6379"
private val FAILURE: ClientFailure = ClientFailure.Connection(Phase.Reply)

@OptIn(ExperimentalCoroutinesApi::class)
class EventLogsTest : FunSpec({
    context("the events of a client") {
        test("are logged on their level with a constant message") {
            val logger = RecordingLogger()
            listOf(
                ClientEvent.Connected(client = CLIENT, node = NODE, connection = 1, isDowngraded = false),
                ClientEvent.ConnectFailed(client = CLIENT, node = NODE, failure = FAILURE),
                ClientEvent.ConnectionLost(client = CLIENT, node = NODE, connection = 1, failure = FAILURE),
                ClientEvent.ReplyOrphaned(client = CLIENT, connection = 1),
                ClientEvent.Reauthenticated(client = CLIENT, connections = 2),
                ClientEvent.ReauthenticationFailed(client = CLIENT, node = NODE, connection = 1, failure = FAILURE),
                ClientEvent.ReplicaChanged(client = CLIENT, node = NODE, isServing = true),
                ClientEvent.ReplicaChanged(client = CLIENT, node = NODE, isServing = false),
                ClientEvent.Closed(CLIENT),
            ).forEach { event -> EventLogs.log(event, logger) }
            logger.levels shouldBe listOf(
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Debug,
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Info,
            )
            logger.messages.first() shouldBe "A connection to Redis was opened"
        }
    }

    context("the events of a Pub/Sub") {
        test("are logged on their level with a constant message") {
            val logger = RecordingLogger()
            listOf(
                PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = false),
                PubSubEvent.ConnectFailed(client = CLIENT, failure = FAILURE),
                PubSubEvent.ConnectionLost(client = CLIENT, failure = null),
                PubSubEvent.ConnectionLost(client = CLIENT, failure = FAILURE),
                PubSubEvent.Unsupported(client = CLIENT, protocol = Protocol.Resp2),
                PubSubEvent.Unsupported(client = CLIENT, protocol = null),
                PubSubEvent.Closed(CLIENT),
            ).forEach { event -> EventLogs.log(event, logger) }
            logger.levels shouldBe listOf(
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Warn,
                LogLevel.Info,
            )
        }
    }

    context("logging a bus").config(coroutineTestScope = true) {
        test("writes every event published on it") {
            val bus = testEventBus(backgroundScope)
            val logger = RecordingLogger()
            logEvents(bus, logger, backgroundScope)
            testScheduler.runCurrent()
            Emitter(bus, ClientEvent.TOPIC).emit { ClientEvent.Closed(CLIENT) }
            Emitter(bus, PubSubEvent.TOPIC).emit { PubSubEvent.Closed(CLIENT) }
            testScheduler.runCurrent()
            logger.messages.size shouldBe 2
        }
    }
})
