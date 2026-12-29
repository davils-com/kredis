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

package com.davils.kredis.core

import com.davils.knot.failure.FailureOrigin
import com.davils.kredis.core.fixture.FixedGauges
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.configurationOf
import com.davils.kredis.core.fixture.factoryOf
import com.davils.kredis.core.internal.connection.ConnectionFan
import com.davils.kredis.core.internal.pool.ConnectionPool
import com.davils.kredis.core.internal.replica.Replica
import com.davils.kredis.core.internal.replica.Router
import com.davils.kredis.core.internal.telemetry.Telemetry
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DEFECT: String = "a defect"
private const val RUNS: Int = 3

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun checkReported(scope: TestScope, loop: String, runs: Int, configure: ClientBuilder.() -> Unit) {
    val logger = RecordingLogger()
    val failures = RecordingFailures(scope.backgroundScope)
    val configuration = configurationOf(scope.testScheduler.timeSource) {
        this.logger = logger
        this.failures = failures.handler
        configure()
    }
    val factory = scope.factoryOf(configuration, ScriptedTransport(ScriptedServer()))
    val fan = ConnectionFan(size = 1, factory = factory, isTracked = false)
    val replicas = configuration.replicas.addresses.map { Replica(fan) }
    val maintenance = Maintenance(
        scope = scope.backgroundScope,
        configuration = configuration,
        pool = ConnectionPool(configuration.pool, factory, scope.testScheduler.timeSource),
        router = Router(
            primary = fan,
            replicas = replicas,
            readFrom = ReadFrom.PreferReplica,
            onChanged = { _, _ -> error(DEFECT) },
        ),
        telemetry = Telemetry(configuration),
        connections = { emptyList() },
        gauges = FixedGauges,
        reauthenticate = { error(DEFECT) },
    )
    maintenance.start()
    scope.testScheduler.advanceTimeBy(RUNS.minutes + 1.seconds)
    val failure = failures.next()
    failure.origin shouldBe FailureOrigin.Component(kind = "redis-client-$loop", name = configuration.name)
    failure.cause.message shouldBe DEFECT
    logger.failuresIn(loop).size shouldBe runs
}

class MaintenanceTest : FunSpec({
    context("an unexpected failure of the maintenance").config(coroutineTestScope = true) {
        test("in the reauthentication is reported in every run") {
            checkReported(this, "reauthentication", runs = RUNS) { reauthentication = 1.minutes }
        }

        test("in the probe of the replicas is reported once per change") {
            checkReported(this, "replicas", runs = 1) {
                connection { heartbeat { interval = 1.minutes } }
                replicas { replica("replica") }
            }
        }
    }
})
