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

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.failure.RejectionKind
import com.davils.kredis.core.fixture.FixedGauges
import com.davils.kredis.core.fixture.configurationOf
import com.davils.kredis.core.internal.telemetry.Meters
import com.davils.kredis.core.internal.telemetry.Telemetry
import com.davils.kredis.core.telemetry.ClientEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds

private const val NODE: String = "node:1"
private const val PRIMARY: String = "localhost:6379"

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetryTest : FunSpec({
    context("the telemetry of a client").config(coroutineTestScope = true) {
        test("registers every meter and publishes every event") {
            val registry = meterRegistry()
            val bus = testEventBus(backgroundScope)
            val topic = bus.declare(ClientEvent.TOPIC).getOrThrow()
            val seen = mutableListOf<ClientEvent>()
            backgroundScope.launch { topic.events().collect { envelope -> seen += envelope.payload } }
            testScheduler.runCurrent()
            val configuration = configurationOf(testScheduler.timeSource) {
                protocol = Protocol.Resp3
            }
            val telemetry = Telemetry(
                configurationOf(null) {
                    telemetry {
                        meters = registry
                        events = bus
                        timeSource = testScheduler.timeSource
                    }
                },
            )
            configuration.protocol shouldBe Protocol.Resp3
            val failure = ClientFailure.Connection(Phase.Reply)
            telemetry.gauges(FixedGauges)
            telemetry.traced("GET") { Outcome.Success(Unit) }
            telemetry.traced("GET") { Outcome.Failure(failure) }
            telemetry.traced("GET") { Outcome.Failure(ClientFailure.Rejected(RejectionKind.RateLimited)) }
            telemetry.traced("GET") { Outcome.Failure(ClientFailure.Closed) }
            telemetry.traced("PIPELINE", batch = 2) { Outcome.Success(Unit) }
            val cancelled = async { telemetry.traced<Unit>("GET") { awaitCancellation() } }
            yield()
            cancelled.cancel()
            telemetry.orphaned(1)
            telemetry.lost(NODE, 1, failure)
            telemetry.pushDropped(1)
            val info = ServerInfo(version = "8", mode = "standalone", role = "master", protocol = Protocol.Resp2)
            telemetry.opened(node = NODE, connection = 1, info = info, duration = 1.milliseconds)
            telemetry.failed(NODE, failure, 1.milliseconds)
            telemetry.lastOpenFailure shouldBe null
            telemetry.failed(PRIMARY, failure, 1.milliseconds)
            telemetry.lastOpenFailure shouldBe failure
            telemetry.reauthenticated(1)
            telemetry.replica(NODE, isServing = false)
            telemetry.closed()
            testScheduler.runCurrent()
            val names = registry.snapshot().families.map { family -> family.descriptor.name.value }
            names shouldContainAll listOf(
                Meters.COMMANDS,
                Meters.DURATION,
                Meters.CONNECT,
                Meters.LOST,
                Meters.ORPHANED,
                Meters.DROPPED,
                Meters.CONNECTIONS,
            )
            seen.map { event -> event::class.simpleName } shouldContainAll listOf(
                "ReplyOrphaned",
                "ConnectionLost",
                "Connected",
                "ConnectFailed",
                "Reauthenticated",
                "ReplicaChanged",
                "Closed",
            )
            seen.filterIsInstance<ClientEvent.Connected>().single().isDowngraded shouldBe true
        }
    }
})
