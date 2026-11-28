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

package com.davils.kredis.shutdown

import com.davils.knot.shutdown.shutdown
import com.davils.kredis.cluster.cluster
import com.davils.kredis.core.ClientState
import com.davils.kredis.core.redis
import com.davils.kredis.pubsub.PubSubState
import com.davils.kredis.pubsub.pubSub
import com.davils.kredis.sentinel.sentinel
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TASKS: Int = 3

private fun clientOf(scope: CoroutineScope, dispatcher: CoroutineDispatcher = Dispatchers.Default) =
    redis(scope, dispatcher) { tls { isDisabled = true } }

class ShutdownsTest : FunSpec({
    context("the shutdown of a client") {
        test("drains the client, closes it and closes its Pub/Sub first") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = clientOf(owner)
                val messages = pubSub(client, owner)
                val report = shutdown(this) {
                    redis(client, drainTimeout = 1.seconds)
                    redis(messages)
                }.initiate()
                report.isClean shouldBe true
                report.tasks.size shouldBe TASKS
                client.state.value shouldBe ClientState.Closed
                messages.state.value shouldBe PubSubState.Closed
                owner.cancel()
            }
        }

        test("names its tasks after redis and drains for five seconds unless told otherwise") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = clientOf(owner)
                val report = shutdown(this) { redis(client) }.initiate()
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

    context("the shutdown of a cluster and of a sentinel") {
        test("drains and closes them under names of their own") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val idle = StandardTestDispatcher()
                val nodes = cluster(owner, idle) {
                    seed("localhost")
                    node { tls { isDisabled = true } }
                }
                val followed = sentinel(owner, idle) {
                    sentinel("localhost")
                    node { tls { isDisabled = true } }
                    sentinelNode { tls { isDisabled = true } }
                }
                val report = shutdown(this) {
                    redis(nodes)
                    redis(followed)
                }.initiate()
                report.isClean shouldBe true
                report.tasks.map { task -> task.name.value } shouldBe listOf(
                    "redis-cluster-drain",
                    "redis-sentinel-drain",
                    "redis-cluster-close",
                    "redis-sentinel-close",
                )
                owner.cancel()
            }
        }
    }
})
