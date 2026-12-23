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

import com.davils.knot.shutdown.shutdown
import com.davils.kredis.core.ClientState
import com.davils.kredis.core.redis
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.time.Duration.Companion.seconds

class PubSubShutdownsTest : FunSpec({
    context("the shutdown of a Pub/Sub") {
        test("closes it before its client is closed") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = redis(owner, StandardTestDispatcher()) { tls { isDisabled = true } }
                val messages = pubSub(client, owner)
                val report = shutdown(this) {
                    redis(client, drainTimeout = 1.seconds)
                    redis(messages)
                }.initiate()
                report.isClean shouldBe true
                report.tasks.map { task -> task.name.value } shouldBe
                    listOf("redis-drain", "redis-pubsub", "redis-close")
                client.state.value shouldBe ClientState.Closed
                messages.state.value shouldBe PubSubState.Closed
                owner.cancel()
            }
        }
    }
})
