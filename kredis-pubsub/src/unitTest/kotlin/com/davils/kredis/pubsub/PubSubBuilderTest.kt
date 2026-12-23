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

package com.davils.kredis.pubsub

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.redis
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val NEWS_KEY: Key = Key.of("news")

@OptIn(ExperimentalCoroutinesApi::class)
class PubSubBuilderTest : FunSpec({
    context("the configuration").config(coroutineTestScope = true) {
        test("has defaults") {
            val defaults = PubSubBuilder().build()

            defaults.bufferCapacity shouldBe PubSubBuilder.DEFAULT_BUFFER_CAPACITY
            defaults.overflow shouldBe Overflow.DropOldest
            defaults.backoff shouldBe PubSubBuilder.DEFAULT_BACKOFF
            defaults.meters shouldBe null
            defaults.events shouldBe null
            defaults.toString() shouldBe "PubSubConfiguration(bufferCapacity=1024, overflow=DropOldest, " +
                "backoff=${PubSubBuilder.DEFAULT_BACKOFF}, meters=false, events=false)"
        }

        test("takes a buffer at its limits") {
            val smallest = PubSubBuilder()
            smallest.bufferCapacity = 1
            val largest = PubSubBuilder()
            largest.bufferCapacity = PubSubBuilder.MAX_BUFFER_CAPACITY
            largest.meters = meterRegistry()
            largest.events = testEventBus(backgroundScope)

            smallest.build().bufferCapacity shouldBe 1
            largest.build().toString() shouldBe "PubSubConfiguration(bufferCapacity=65536, overflow=DropOldest, " +
                "backoff=${PubSubBuilder.DEFAULT_BACKOFF}, meters=true, events=true)"
        }

        test("refuses a buffer beyond its limits and a backoff that never waits, all at once") {
            val empty = PubSubBuilder()
            empty.bufferCapacity = 0
            empty.backoff = fixed(Duration.ZERO)
            val large = PubSubBuilder()
            large.bufferCapacity = PubSubBuilder.MAX_BUFFER_CAPACITY + 1

            val refused = shouldThrow<ValidationException> { empty.build() }
            val tooLarge = shouldThrow<ValidationException> { large.build() }

            refused.report.errors.map { violation -> violation.code } shouldBe listOf(
                ViolationCodes.INVALID_BUFFER_CAPACITY,
                ViolationCodes.INVALID_BACKOFF,
            )
            tooLarge.report.errors
                .single()
                .code shouldBe ViolationCodes.INVALID_BUFFER_CAPACITY
        }

        test("cannot be changed once it was built") {
            val builder = PubSubBuilder()
            builder.backoff = fixed(1.seconds)
            builder.build()

            shouldThrow<IllegalStateException> { builder.bufferCapacity = 1 }
            shouldThrow<IllegalStateException> { builder.overflow = Overflow.DropLatest }
            shouldThrow<IllegalStateException> { builder.backoff = fixed(1.seconds) }
            shouldThrow<IllegalStateException> { builder.meters = null }
            shouldThrow<IllegalStateException> { builder.events = null }
            shouldThrow<IllegalStateException> { builder.logger = Logger.None }
            shouldThrow<IllegalStateException> { builder.failures = null }
        }
    }

    context("the Pub/Sub of a client").config(coroutineTestScope = true) {
        test("ends when its client was closed") {
            val client: Client = redis(backgroundScope, UnconfinedTestDispatcher(testScheduler)) {
                tls { isDisabled = true }
            }
            client.close()
            val pubSub = pubSub(client, backgroundScope)

            pubSub.subscribe(listOf(NEWS_KEY)).toList() shouldBe emptyList()

            pubSub.state.value shouldBe PubSubState.Closed
            pubSub.configuration.bufferCapacity shouldBe PubSubBuilder.DEFAULT_BUFFER_CAPACITY
        }

        test("refuses an invalid configuration") {
            val client: Client = redis(backgroundScope, UnconfinedTestDispatcher(testScheduler)) {
                tls { isDisabled = true }
            }
            client.close()

            shouldThrow<ValidationException> { pubSub(client, backgroundScope) { bufferCapacity = 0 } }
        }
    }
})
