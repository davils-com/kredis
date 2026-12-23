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

package com.davils.kredis.patterns.queue

import com.davils.knot.failure.FailureOrigin
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.fixture.fake.BreakableTimeSource
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.fixture.fake.ThrowingLogger
import com.davils.kredis.patterns.fixture.LOADING
import com.davils.kredis.patterns.queue.fixture.QueueServer
import com.davils.kredis.patterns.queue.fixture.delivered
import com.davils.kredis.patterns.queue.fixture.payload
import com.davils.kredis.patterns.queue.fixture.read
import com.davils.kredis.patterns.queue.fixture.taken
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.ExperimentalCoroutinesApi

private const val FIRST: String = "1-0"
private const val SECOND: String = "2-0"
private const val PAYLOAD: String = "payload-4711"
private const val SHORT: String = "job"
private val ORIGIN: FailureOrigin =
    FailureOrigin.Component(kind = "redis-patterns-consumer", name = QueueServer.NAME)

@OptIn(ExperimentalCoroutinesApi::class)
class ConsumerFailuresTest : FunSpec({
    context("an unexpected failure of a consumer").config(coroutineTestScope = true) {
        test("in the codec is reported besides the dead letter, and the consumer goes on") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val server = QueueServer().installed()
            server.reads += read(listOf(payload(FIRST to PAYLOAD), payload(SECOND to SHORT)))
            val codec = Codecs.codec(encoder = Codecs.utf8::encode) { bytes ->
                check(bytes.size == SHORT.length) { PAYLOAD }
                Codecs.utf8.decode(bytes)
            }
            val queue = server.queue(codec) {
                this.logger = logger
                this.failures = failures.handler
            }
            queue.taken(count = 1) shouldBe listOf(delivered(SECOND to SHORT))
            val failure = failures.next()
            failure.origin shouldBe ORIGIN
            failure.cause.message shouldBe PAYLOAD
            logger.messages shouldBe
                listOf("Background work of Kredis failed unexpectedly", "An entry of a queue became a dead letter")
            logger.text shouldNotContain PAYLOAD
        }

        test("that ends it reaches the handler, the log and the collector") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val server = QueueServer().installed()
            server.reads += read(listOf(payload(FIRST to SHORT)))
            val clock = BreakableTimeSource(testScheduler.timeSource)
            clock.isBroken = true
            val queue = server.texts {
                timeSource = clock
                this.logger = logger
                this.failures = failures.handler
            }
            shouldThrow<IllegalStateException> { queue.taken(count = 1) }.message shouldBe BreakableTimeSource.MESSAGE
            failures.next().origin shouldBe ORIGIN
            logger.failuresIn("consumer").size shouldBe 1
        }
    }

    context("the log of a queue").config(coroutineTestScope = true) {
        test("needs no event bus and reports no consumer that was cancelled") {
            val logger = RecordingLogger()
            val server = QueueServer().installed()
            server.groups += LOADING
            server.reads += read(listOf(payload(FIRST to PAYLOAD)))
            val queue = server.texts { this.logger = logger }
            queue.taken(count = 1) shouldBe listOf(delivered(FIRST to PAYLOAD))
            logger.messages shouldBe listOf("A consumer of a queue was interrupted")
            logger.text shouldNotContain PAYLOAD
        }

        test("never breaks the queue when the logger throws") {
            val server = QueueServer().installed()
            val queue = server.texts { logger = ThrowingLogger() }
            queue.reject(delivered(FIRST to SHORT)) shouldBe Outcome.Success(true)
        }
    }
})
