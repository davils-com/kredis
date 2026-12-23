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

package com.davils.kredis.core

import com.davils.knot.failure.FailureOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.fixture.fake.ThrowingLogger
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

private const val COMPONENT: String = "client"
private const val NAME: String = "orders"
private const val LOOP: String = "heartbeat"
private const val DETAIL: String = "payload-4711"

private fun reporterOf(logger: Logger, failures: RecordingFailures? = null): Reporter =
    Reporter(root = logger, failures = failures?.handler, component = COMPONENT, name = NAME)

class ReporterTest : FunSpec({
    context("a reporter").config(coroutineTestScope = true) {
        test("writes to the logger of its component") {
            val logger = RecordingLogger()
            reporterOf(logger).write(LogLevel.Debug) { "a message" }
            val record = logger.records.single()
            record.logger shouldBe "kredis.client"
            record.level shouldBe LogLevel.Debug
            record.message shouldBe "a message"
        }

        test("names an unexpected failure in the log without its message and hands it to the handler") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val cause = IllegalStateException(DETAIL)
            reporterOf(logger, failures).unexpected(LOOP, cause)
            val failure = failures.next()
            failure.cause shouldBe cause
            failure.origin shouldBe FailureOrigin.Component(kind = "redis-client-heartbeat", name = NAME)
            val record = logger.records.single()
            record.level shouldBe LogLevel.Error
            record.fields shouldBe mapOf(
                "component" to COMPONENT,
                "name" to NAME,
                "loop" to LOOP,
                "error" to "java.lang.IllegalStateException",
            )
            logger.text shouldNotContain DETAIL
        }

        test("contains a logger that throws and still tells the handler") {
            val failures = RecordingFailures(backgroundScope)
            val emitting = ThrowingLogger()
            reporterOf(emitting, failures).unexpected(LOOP, IllegalStateException("first"))
            failures.next().cause.message shouldBe "first"
            emitting.calls shouldBe 1
            val nameless = ThrowingLogger(isNaming = false)
            reporterOf(nameless, failures).unexpected("reader", IllegalArgumentException("second"))
            failures.next().cause.message shouldBe "second"
            nameless.calls shouldBe 0
        }

        test("reports what guarded work throws without a handler as well") {
            val logger = RecordingLogger()
            reporterOf(logger).guarded(LOOP) { error(DETAIL) }
            logger.failuresIn(LOOP).size shouldBe 1
        }

        test("never reports the cancellation of its caller") {
            val logger = RecordingLogger()
            val job = launch { reporterOf(logger).guarded(LOOP) { Job().join() } }
            yield()
            job.cancelAndJoin()
            logger.records shouldBe emptyList()
            shouldThrow<CancellationException> {
                val cancelled = Job()
                cancelled.cancel()
                withContext(cancelled) { reporterOf(logger).guarded(LOOP) { yield() } }
            }
        }
    }
})
