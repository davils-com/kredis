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

import com.davils.knot.shutdown.shutdown
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ConsumerShutdownsTest : FunSpec({
    context("the shutdown of a consumer") {
        test("cancels the coroutine and waits for it to end") {
            coroutineScope {
                val consumer = launch { awaitCancellation() }
                val report = shutdown(this) { consumer(consumer) }.initiate()
                report.isClean shouldBe true
                report.tasks.map { task -> task.name.value } shouldBe listOf("redis-consumer")
                consumer.isCancelled shouldBe true
            }
        }

        test("fails its task when the coroutine does not end in time") {
            coroutineScope {
                val stubborn = CompletableDeferred<Unit>()
                val consumer = launch {
                    withContext(NonCancellable) { stubborn.await() }
                }
                val report = shutdown(this) { consumer(consumer, stopTimeout = 10.milliseconds) }.initiate()
                report.isClean shouldBe false
                stubborn.complete(Unit)
            }
        }

        test("refuses a stop timeout that is negative or not finite") {
            coroutineScope {
                shouldThrow<IllegalArgumentException> { shutdown(this) { consumer(Job(), stopTimeout = (-1).seconds) } }
                shouldThrow<IllegalArgumentException> {
                    shutdown(this) { consumer(Job(), stopTimeout = Duration.INFINITE) }
                }
            }
        }
    }
})
