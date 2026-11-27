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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.commands.stream.StreamEntry
import com.davils.kredis.commands.stream.StreamId
import com.davils.kredis.commands.stream.Streams
import com.davils.kredis.core.Client
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.command.Value
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.decodeToString
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val JOBS: Int = 20
private const val JOB: String = "job"
private const val WORKER: String = "worker"
private const val REASON: String = "reason"
private const val EXHAUSTED: String = "exhausted"

private fun nameOf(): String = "jobs-${UUID.randomUUID()}"

private fun queueOf(client: Client, name: String, consumer: String, configure: QueueBuilder.() -> Unit = {}) =
    queue(client, Codecs.utf8) {
        this.name = name
        this.consumer = consumer
        blockTimeout = 100.milliseconds
        visibilityTimeout = 500.milliseconds
        configure()
    }

private suspend fun deadLettersOf(client: Client, queue: Queue<String>): List<StreamEntry> {
    val range = client.execute(Streams.range(queue.deadLetters))
    return range.getOrNull().orEmpty()
}

private suspend fun awaitDeadLetter(client: Client, queue: Queue<String>): StreamEntry = withTimeout(15.seconds) {
    var found = deadLettersOf(client, queue)
    while (found.isEmpty()) {
        delay(100.milliseconds)
        found = deadLettersOf(client, queue)
    }
    found.single()
}

private fun StreamEntry.field(name: String): String? {
    val value = fields[Value.of(name)] ?: return null
    return value.bytes.decodeToString()
}

class QueueIntegrationTest : FunSpec({
    context("a queue").config(enabledIf = { Docker.isAvailable }) {
        test("hands every entry to one consumer of the group") {
            coroutineScope {
                val first = TestClients.plain(this, Servers.plain)
                val second = TestClients.plain(this, Servers.plain, database = first.configuration.endpoint.database)
                val name = nameOf()
                val queues = listOf(queueOf(first, name, "one"), queueOf(second, name, "two"))
                val received = Channel<Delivery<String>>(Channel.UNLIMITED)
                val consumers = queues.map { queue ->
                    launch {
                        queue.consume().collect { delivery ->
                            queue.acknowledge(delivery) shouldBe Outcome.Success(true)
                            received.send(delivery)
                        }
                    }
                }
                repeat(
                    JOBS,
                ) { index -> queues[0].enqueue("$JOB-$index").shouldBeInstanceOf<Outcome.Success<StreamId>>() }

                val values = withTimeout(30.seconds) { List(JOBS) { received.receive().value } }

                values.toSet() shouldBe List(JOBS) { index -> "$JOB-$index" }.toSet()
                consumers.forEach { consumer -> consumer.cancelAndJoin() }
                first.execute(Streams.length(queues[0].stream)) shouldBe Outcome.Success(0L)
                first.close()
                second.close()
            }
        }

        test("delivers an entry again once its visibility timeout passed") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val name = nameOf()
                val crashed = queueOf(client, name, "crashed")
                val healthy = queueOf(client, name, "healthy")
                val id = crashed.enqueue(JOB).shouldBeInstanceOf<Outcome.Success<StreamId>>().value

                val lost = withTimeout(10.seconds) { crashed.consume().first() }
                val again = withTimeout(10.seconds) { healthy.consume().first() }

                lost shouldBe Delivery(id, JOB, 1)
                again shouldBe Delivery(id, JOB, 2)
                healthy.acknowledge(again) shouldBe Outcome.Success(true)
                crashed.acknowledge(lost) shouldBe Outcome.Success(false)
                client.close()
            }
        }

        test("moves an entry to the dead letters after its last delivery") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val name = nameOf()
                val queue = queueOf(client, name, WORKER) { maxDeliveries = 2 }
                val id = queue.enqueue(JOB).shouldBeInstanceOf<Outcome.Success<StreamId>>().value
                val deliveries = Channel<Delivery<String>>(Channel.UNLIMITED)
                val consumer = launch { queue.consume().collect { delivery -> deliveries.send(delivery) } }

                val dead = awaitDeadLetter(client, queue)

                consumer.cancelAndJoin()
                List(2) { deliveries.receive().attempt } shouldBe listOf(1L, 2L)
                dead.field("origin") shouldBe id.text
                dead.field("deliveries") shouldBe "2"
                dead.field(REASON) shouldBe EXHAUSTED
                dead.field("payload") shouldBe JOB
                client.execute(Streams.length(queue.stream)) shouldBe Outcome.Success(0L)
                client.close()
            }
        }

        test("moves a rejected entry and an unreadable one to the dead letters") {
            coroutineScope {
                val client = TestClients.plain(this, Servers.plain)
                val name = nameOf()
                val queue = queueOf(client, name, WORKER)
                queue.enqueue(JOB)
                val delivery = withTimeout(10.seconds) { queue.consume().first() }

                queue.reject(delivery) shouldBe Outcome.Success(true)
                awaitDeadLetter(client, queue).field(REASON) shouldBe "rejected"

                val other = queueOf(client = client, name = nameOf(), consumer = WORKER)
                client.execute(Streams.add(other.stream, mapOf(Value.of("other") to Value.of("x"))))
                val consumer = launch { other.consume().collect { } }
                val unreadable = awaitDeadLetter(client, other)
                consumer.cancelAndJoin()

                unreadable.field(REASON) shouldBe "unreadable"
                unreadable.field("other") shouldBe "x"
                client.close()
            }
        }
    }
})
