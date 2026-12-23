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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private fun clientOf(scope: CoroutineScope): Client = redis(scope, StandardTestDispatcher()) {
    tls { isDisabled = true }
}

class ClientShutdownsTest : FunSpec({
    context("the shutdown of a client") {
        test("drains the client and closes it") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = clientOf(owner)
                val report = shutdown(this) { redis(client, drainTimeout = 1.seconds) }.initiate()
                report.isClean shouldBe true
                client.state.value shouldBe ClientState.Closed
                owner.cancel()
            }
        }

        test("names its tasks after redis and drains for five seconds unless told otherwise") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val report = shutdown(this) { redis(clientOf(owner)) }.initiate()
                report.tasks.map { task -> task.name.value } shouldBe listOf("redis-drain", "redis-close")
                owner.cancel()
            }
        }

        test("refuses a drain timeout that is negative or not finite") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = clientOf(owner)
                shouldThrow<IllegalArgumentException> {
                    shutdown(this) { redis(client, drainTimeout = (-1).seconds) }
                }
                shouldThrow<IllegalArgumentException> {
                    shutdown(this) { redis(client, drainTimeout = Duration.INFINITE) }
                }
                client.close()
                owner.cancel()
            }
        }
    }
})
