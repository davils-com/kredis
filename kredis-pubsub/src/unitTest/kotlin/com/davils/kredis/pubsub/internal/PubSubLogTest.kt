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
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.pubsub.PubSubEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val CLIENT: String = "orders"
private val FAILURE: ClientFailure = ClientFailure.Connection(Phase.Reply)

class PubSubLogTest : FunSpec({
    context("the log of a Pub/Sub") {
        test("writes every event on its level with a constant message and its fields") {
            val logger = RecordingLogger()
            val log = PubSubLog(Reporter(root = logger, failures = null, component = "pubsub", name = CLIENT))
            listOf(
                PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = false),
                PubSubEvent.ConnectFailed(client = CLIENT, failure = FAILURE),
                PubSubEvent.ConnectionLost(client = CLIENT, failure = null),
                PubSubEvent.ConnectionLost(client = CLIENT, failure = FAILURE),
                PubSubEvent.Unsupported(client = CLIENT, protocol = Protocol.Resp2),
                PubSubEvent.Unsupported(client = CLIENT, protocol = null),
                PubSubEvent.Closed(CLIENT),
            ).forEach(log::write)
            logger.records.map { record -> record.toString() } shouldBe listOf(
                "Info kredis.pubsub: The subscriptions to Redis are active " +
                    "{client=orders, topics=1, resubscribed=false}",
                "Warn kredis.pubsub: The connection of the subscriptions could not be opened " +
                    "{client=orders, failure=Connection(phase=Reply)}",
                "Warn kredis.pubsub: The connection of the subscriptions broke {client=orders, failure=null}",
                "Warn kredis.pubsub: The connection of the subscriptions broke " +
                    "{client=orders, failure=Connection(phase=Reply)}",
                "Warn kredis.pubsub: The server cannot carry the subscriptions {client=orders, protocol=Resp2}",
                "Warn kredis.pubsub: The server cannot carry the subscriptions {client=orders, protocol=null}",
                "Info kredis.pubsub: The subscriptions to Redis were closed {client=orders}",
            )
        }
    }
})
