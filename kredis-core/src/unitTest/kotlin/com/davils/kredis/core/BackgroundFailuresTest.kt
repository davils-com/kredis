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
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.internal.connection.FailingRead
import com.davils.kredis.core.internal.transport.TransportApi
import com.davils.kredis.core.internal.transport.TransportOpen
import com.davils.kredis.fixture.fake.BreakableTimeSource
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val NAME: String = "orders"
private const val BROKEN: String = "a socket that throws"

private fun originOf(loop: String): FailureOrigin = FailureOrigin.Component(kind = "redis-client-$loop", name = NAME)

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun checkReported(scope: TestScope, loop: String, configure: ClientBuilder.() -> Unit) {
    val logger = RecordingLogger()
    val failures = RecordingFailures(scope.backgroundScope)
    val clock = BreakableTimeSource(scope.testScheduler.timeSource)
    val client = scope.clientOf(ScriptedTransport(ScriptedServer()), isTimed = false) {
        name = NAME
        this.logger = logger
        this.failures = failures.handler
        telemetry { timeSource = clock }
        configure()
    }
    client.connect()
    client.exclusive { }
    clock.isBroken = true
    scope.testScheduler.advanceTimeBy(2.minutes)
    val failure = failures.next()
    failure.origin shouldBe originOf(loop)
    failure.cause.message shouldBe BreakableTimeSource.MESSAGE
    val messages = logger.failuresIn(loop).map { record -> record.message }
    messages shouldContain "Background work of Kredis failed unexpectedly"
}

class BackgroundFailuresTest : FunSpec({
    context("an unexpected failure").config(coroutineTestScope = true) {
        test("of the eviction reaches the handler and the log") {
            checkReported(this, "eviction") {
                pool { evictionInterval = 1.minutes }
                connection { heartbeat { isEnabled = false } }
            }
        }

        test("of the heartbeat reaches the handler and the log") {
            checkReported(this, "heartbeat") { connection { heartbeat { interval = 1.seconds } } }
        }

        test("of the reader breaks its connection and reaches the handler and the log") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val scripted = ScriptedTransport(ScriptedServer())
            val transport = TransportApi { request ->
                scripted.open(request)
                TransportOpen.Opened(FailingRead({ IllegalStateException(BROKEN) }, scripted.channels.last()))
            }
            val client = clientOf(transport) {
                name = NAME
                this.logger = logger
                this.failures = failures.handler
                resilience { attempts = 1 }
            }
            client.connect().failsWith<ClientFailure.Protocol>()
            val failure = failures.next()
            failure.origin shouldBe originOf("reader")
            failure.cause.message shouldBe BROKEN
            logger.failuresIn("reader").size shouldBe 1
        }
    }
})
