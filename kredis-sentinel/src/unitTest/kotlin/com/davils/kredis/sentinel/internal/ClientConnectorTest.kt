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

import com.davils.kore.kheck.Logger
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.sentinel.SentinelBuilder
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.R
import com.davils.kredis.sentinel.fixture.S1
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.StandardTestDispatcher

private fun TestScope.connectorOf(configure: SentinelBuilder.() -> Unit): ClientConnector {
    val builder = SentinelBuilder()
    builder.sentinel(HOST, S1.port)
    builder.configure()
    return ClientConnector(builder.build(), backgroundScope, StandardTestDispatcher(testScheduler))
}

class ClientConnectorTest : FunSpec({
    context("the clients of the primary and of its replicas").config(coroutineTestScope = true) {
        test("use the logger and the failure handler of the sentinel client") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val connector = connectorOf {
                this.logger = logger
                this.failures = failures.handler
                node { tls { isDisabled = true } }
            }
            val clients = listOf(connector.data(P, listOf(R)), connector.probe(R)).map { peer -> peer.client }
            clients.map { client -> client.configuration.logger } shouldBe listOf(logger, logger)
            clients.map { client -> client.configuration.failures } shouldBe List(2) { failures.handler }
        }

        test("use their own ones when the node sets them") {
            val connector = connectorOf {
                logger = RecordingLogger()
                node {
                    tls { isDisabled = true }
                    logger = Logger.None
                }
            }
            val client = connector.probe(R).client
            client.configuration.logger shouldBe Logger.None
        }
    }

    context("the client of a sentinel").config(coroutineTestScope = true) {
        test("logs with its subscriptions to the logger of the sentinel client") {
            val logger = RecordingLogger()
            val connector = connectorOf {
                this.logger = logger
                sentinelNode { tls { isDisabled = true } }
            }
            connector.sentinel(S1).close()
            logger.records.map { record -> record.logger } shouldBe listOf("kredis.pubsub", "kredis.client")
        }
    }
})
