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
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.fixture.fake.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val CLIENT: String = "orders"
private const val NODE: String = "cache:6379"
private val FAILURE: ClientFailure = ClientFailure.Connection(Phase.Reply)

class ClientLogTest : FunSpec({
    context("the log of a client") {
        test("writes every event on its level with a constant message and its fields") {
            val logger = RecordingLogger()
            val log = ClientLog(Reporter(root = logger, failures = null, component = "client", name = CLIENT))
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
            ).forEach(log::write)
            logger.records.map { record -> record.toString() } shouldBe listOf(
                "Info kredis.client: A connection to Redis was opened " +
                    "{client=orders, node=cache:6379, connection=1, downgraded=false}",
                "Warn kredis.client: A connection to Redis could not be opened " +
                    "{client=orders, node=cache:6379, failure=Connection(phase=Reply)}",
                "Warn kredis.client: A connection to Redis broke " +
                    "{client=orders, node=cache:6379, connection=1, failure=Connection(phase=Reply)}",
                "Debug kredis.client: A reply arrived for a call that had been cancelled " +
                    "{client=orders, connection=1}",
                "Info kredis.client: The connections to Redis authenticated again {client=orders, connections=2}",
                "Warn kredis.client: A connection to Redis could not authenticate again and keeps its identity " +
                    "{client=orders, node=cache:6379, connection=1, failure=Connection(phase=Reply)}",
                "Info kredis.client: A replica of Redis changed whether it serves reads " +
                    "{client=orders, node=cache:6379, serving=true}",
                "Warn kredis.client: A replica of Redis changed whether it serves reads " +
                    "{client=orders, node=cache:6379, serving=false}",
                "Info kredis.client: A client of Redis was closed {client=orders}",
            )
        }
    }
})
