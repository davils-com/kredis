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

package com.davils.kredis.cluster.internal

import com.davils.kore.kheck.Logger
import com.davils.kredis.cluster.ClusterBuilder
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.StandardTestDispatcher

private fun TestScope.nodeOf(
    logger: Logger,
    failures: RecordingFailures,
    configure: ClientBuilder.() -> Unit = {},
): ClientConfiguration {
    val builder = ClusterBuilder()
    builder.seed(HOST, A.port)
    builder.logger = logger
    builder.failures = failures.handler
    builder.node {
        tls { isDisabled = true }
        configure()
    }
    val connector = ClientConnector(builder.build(), backgroundScope, StandardTestDispatcher(testScheduler))
    return connector.connect(A).client.configuration
}

class ClientConnectorTest : FunSpec({
    context("the client of a node").config(coroutineTestScope = true) {
        test("uses the logger and the failure handler of the cluster") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val node = nodeOf(logger, failures)
            node.logger shouldBe logger
            node.failures shouldBe failures.handler
        }

        test("uses its own ones when the node sets them") {
            val node = nodeOf(RecordingLogger(), RecordingFailures(backgroundScope)) {
                logger = Logger.None
                failures = null
            }
            node.logger shouldBe Logger.None
            node.failures shouldBe null
        }
    }
})
