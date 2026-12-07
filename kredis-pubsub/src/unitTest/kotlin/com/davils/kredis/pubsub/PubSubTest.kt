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
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.pubsub.fixture.CLIENT
import com.davils.kredis.pubsub.fixture.REFUSED
import com.davils.kredis.pubsub.fixture.ScriptedConnection
import com.davils.kredis.pubsub.fixture.ScriptedConnector
import com.davils.kredis.pubsub.fixture.connected
import com.davils.kredis.pubsub.fixture.pubSubOf
import com.davils.kredis.pubsub.fixture.push
import com.davils.kredis.pubsub.fixture.valueOf
import com.davils.kredis.pubsub.internal.Meters
import com.davils.kredis.pubsub.internal.PushConnector
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val NEWS: String = "news"
private const val SPORT: String = "sport"
private const val HELLO: String = "hello"
private const val MESSAGE: String = "message"
private const val PATTERN_MESSAGE: String = "pmessage"
private const val SHARD_MESSAGE: String = "smessage"
private const val PATTERN: String = "n*"
private const val SUBSCRIBE: String = "SUBSCRIBE"
private const val UNSUBSCRIBE: String = "UNSUBSCRIBE"
private const val ATTEMPTS: Int = 3
private const val BATCHES: Int = 4
private const val BATCH: Int = 1_024
private const val PAUSES: Int = 5
private const val NO_PERMISSION: String = "NOPERM this user has no permissions to access one of the channels"

private fun refusalOf(command: String, vararg topics: String): Reply.Push =
    Reply.Push(listOf(Reply.Error(NO_PERMISSION)) + push(command, *topics).elements)

private val NEWS_KEY: Key = Key.of(NEWS)
private val SPORT_KEY: Key = Key.of(SPORT)
private val HELLO_VALUE: Value = Value.of(HELLO)
private val HELLO_BULK: Reply = Reply.Bulk(HELLO_VALUE.bytes)
private val NEWS_MESSAGE: Message = Message.Published(NEWS_KEY, HELLO_VALUE)

private fun channelsOf(count: Int): List<Key> = List(count) { index -> Key.of("c$index") }

@OptIn(ExperimentalCoroutinesApi::class)
class PubSubTest : FunSpec({
    context("subscribing").config(coroutineTestScope = true) {
        test("subscribes while collecting and unsubscribes afterwards") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))

            val received = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            yield()
            connection.send(push(MESSAGE, NEWS, HELLO))

            received.await() shouldBe NEWS_MESSAGE
            yield()
            connection.posted shouldBe listOf(listOf(SUBSCRIBE, NEWS), listOf(UNSUBSCRIBE, NEWS))
            pubSub.state.value shouldBe PubSubState.Subscribed
        }

        test("routes patterns and shards to their own subscribers") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))

            val matched = async { pubSub.subscribePatterns(listOf(PATTERN)).first() }
            val sharded = async { pubSub.subscribeShards(listOf(NEWS_KEY)).first() }
            yield()
            connection.send(push("subscribe", NEWS, "1"))
            connection.send(push(PATTERN_MESSAGE, PATTERN, NEWS, HELLO))
            connection.send(push(SHARD_MESSAGE, NEWS, HELLO))

            matched.await() shouldBe Message.Matched(PATTERN, NEWS_KEY, HELLO_VALUE)
            sharded.await() shouldBe Message.Sharded(NEWS_KEY, HELLO_VALUE)
            connection.posted shouldContain listOf("PSUBSCRIBE", PATTERN)
            connection.posted shouldContain listOf("SSUBSCRIBE", NEWS)
        }

        test("shares one server subscription between collectors") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))

            val first = async {
                val two = pubSub.subscribe(listOf(NEWS_KEY)).take(2)
                two.toList()
            }
            val second = async { pubSub.subscribe(listOf(NEWS_KEY, SPORT_KEY)).first() }
            yield()
            connection.send(push(MESSAGE, NEWS, HELLO))
            second.await()
            connection.send(push(MESSAGE, NEWS, HELLO))
            first.await()
            yield()

            connection.posted shouldBe listOf(
                listOf(SUBSCRIBE, NEWS),
                listOf(SUBSCRIBE, SPORT),
                listOf(UNSUBSCRIBE, SPORT),
                listOf(UNSUBSCRIBE, NEWS),
            )
        }

        test("subscribes right away once the connection is up") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))

            val first = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            delay(1.seconds)
            val second = async { pubSub.subscribe(listOf(SPORT_KEY)).first() }
            delay(1.seconds)
            connection.send(push(MESSAGE, NEWS, HELLO))
            connection.send(push(MESSAGE, SPORT, HELLO))

            first.await().channel shouldBe NEWS_KEY
            second.await().channel shouldBe SPORT_KEY
            connection.posted.take(2) shouldBe listOf(listOf(SUBSCRIBE, NEWS), listOf(SUBSCRIBE, SPORT))
        }

        test("subscribes many topics in batches") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))
            val channels = channelsOf(PubSub.MAX_TOPICS)

            val collector = async { pubSub.subscribe(channels).toList() }
            delay(1.seconds)

            connection.posted.size shouldBe BATCHES
            connection.posted.sumOf { posted -> posted.size - 1 } shouldBe PubSub.MAX_TOPICS
            pubSub.close()
            collector.await() shouldBe emptyList()
        }

        test("ignores pushes it does not understand") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))

            val received = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            yield()
            connection.send(Reply.Push(emptyList()))
            connection.send(Reply.Push(listOf(Reply.Integer(1))))
            connection.send(push("invalidate", NEWS))
            connection.send(push(MESSAGE, NEWS))
            connection.send(push(PATTERN_MESSAGE, PATTERN, NEWS))
            connection.send(push(SHARD_MESSAGE, NEWS))
            connection.send(Reply.Push(listOf(HELLO_BULK, Reply.Integer(1))))
            connection.send(Reply.Push(listOf(push(MESSAGE).elements.single(), Reply.Integer(1), HELLO_BULK)))
            connection.send(push(MESSAGE, SPORT, HELLO))
            connection.send(push(MESSAGE, NEWS, HELLO))

            received.await() shouldBe NEWS_MESSAGE
        }

        test("refuses subscriptions without topics, with too many or with empty ones") {
            val pubSub = pubSubOf(connected())
            val tooMany = channelsOf(PubSub.MAX_TOPICS + 1)

            val empty = shouldThrow<ValidationException> { pubSub.subscribe(emptyList()) }
            val long = shouldThrow<ValidationException> { pubSub.subscribe(tooMany) }
            val blank = shouldThrow<ValidationException> { pubSub.subscribePatterns(listOf("")) }

            empty.report.errors
                .single()
                .code shouldBe ViolationCodes.INVALID_SUBSCRIPTION
            long.report.errors
                .single()
                .code shouldBe ViolationCodes.INVALID_SUBSCRIPTION
            blank.report.errors
                .single()
                .code shouldBe ViolationCodes.INVALID_CHANNEL
            pubSub.subscribeShards(channelsOf(PubSub.MAX_TOPICS)) shouldNotBe null
            pubSub.state.value shouldBe PubSubState.Idle
        }
    }

    context("connections").config(coroutineTestScope = true) {
        test("are opened again with the same subscriptions after they broke") {
            val first = ScriptedConnection()
            val second = ScriptedConnection()
            val connector = ScriptedConnector(
                listOf(Outcome.Success(first), Outcome.Failure(REFUSED), Outcome.Success(second)),
            )
            val registry = meterRegistry()
            val pubSub = pubSubOf(connector) { meters = registry }

            val received = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            yield()
            first.hangUp(REFUSED)
            yield()
            pubSub.state.value shouldBe PubSubState.Reconnecting
            delay(1.minutes)
            second.send(push(MESSAGE, NEWS, HELLO))

            received.await() shouldBe NEWS_MESSAGE
            second.posted.first() shouldBe listOf(SUBSCRIBE, NEWS)
            connector.count shouldBe ATTEMPTS
            first.isClosed shouldBe true
            registry.valueOf(Meters.RECONNECTS) shouldBe 1.0
            registry.valueOf(Meters.MESSAGES) shouldBe 1.0
        }

        test("report what happened to them as events") {
            val recorder = EventRecorder<PubSubEvent>()
            val bus = testEventBus(backgroundScope) { topic(PubSubEvent.TOPIC) }
            bus[PubSubEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
            val first = ScriptedConnection()
            val connector = ScriptedConnector(
                listOf(Outcome.Success(first), Outcome.Failure(REFUSED), Outcome.Success(ScriptedConnection())),
            )
            val pubSub = pubSubOf(connector) {
                events = bus
                backoff = fixed(1.seconds)
            }

            val collector = async { pubSub.subscribe(listOf(NEWS_KEY)).toList() }
            yield()
            first.hangUp()
            delay(1.minutes)
            pubSub.close()
            collector.await() shouldBe emptyList()

            recorder.awaitCount(ATTEMPTS + 2).map { envelope -> envelope.payload } shouldBe listOf(
                PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = false),
                PubSubEvent.ConnectionLost(CLIENT, null),
                PubSubEvent.ConnectFailed(CLIENT, REFUSED),
                PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = true),
                PubSubEvent.Closed(CLIENT),
            )
        }

        test("are carried on RESP2 as on RESP3") {
            val connection = ScriptedConnection(Protocol.Resp2)
            val pubSub = pubSubOf(connected(connection))

            val received = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            yield()
            connection.send(push(MESSAGE, NEWS, HELLO))

            received.await() shouldBe NEWS_MESSAGE
            pubSub.state.value shouldBe PubSubState.Subscribed
            pubSub.close()
        }

        test("are refused when the connection negotiated no protocol") {
            val connection = ScriptedConnection(protocol = null)
            val registry = meterRegistry()
            val pubSub = pubSubOf(connected(connection)) { meters = registry }

            val collector = async { pubSub.subscribe(listOf(NEWS_KEY)).toList() }
            delay(1.seconds)

            collector.await() shouldBe emptyList()
            pubSub.state.value shouldBe PubSubState.Unsupported
            connection.isClosed shouldBe true
            pubSub.subscribe(listOf(NEWS_KEY)).toList() shouldBe emptyList()
            registry.valueOf(Meters.SUBSCRIBERS) shouldBe 0.0
            pubSub.close()
            pubSub.state.value shouldBe PubSubState.Closed
        }

        test("end with the client that was closed") {
            val pubSub = pubSubOf(ScriptedConnector(listOf(Outcome.Failure(ClientFailure.Closed))))

            pubSub.subscribe(listOf(NEWS_KEY)).toList() shouldBe emptyList()

            pubSub.state.value shouldBe PubSubState.Closed
        }
    }

    context("refused subscriptions").config(coroutineTestScope = true) {
        test("end only the flow that asked for the refused topic and keep the connection") {
            val connection = ScriptedConnection()
            val connector = connected(connection)
            val pubSub = pubSubOf(connector)
            val news = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            val sport = async {
                shouldThrow<SubscriptionRefusedException> { pubSub.subscribe(listOf(SPORT_KEY)).first() }
            }
            yield()
            connection.send(refusalOf(SUBSCRIBE, SPORT))
            yield()
            connection.send(push(MESSAGE, NEWS, HELLO))

            news.await() shouldBe NEWS_MESSAGE
            val failure = sport.await().failure.shouldBeInstanceOf<ClientFailure.Server>()
            failure.code shouldBe ErrorCode.NoPermission
            failure.toString() shouldNotContain NO_PERMISSION
            connector.count shouldBe 1
            connection.isClosed shouldBe false
            pubSub.state.value shouldBe PubSubState.Subscribed
        }

        test("unsubscribe the topics of a refused flow that the server had accepted") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))
            val channels = channelsOf(BATCH + 1)
            val refused = async { shouldThrow<SubscriptionRefusedException> { pubSub.subscribe(channels).first() } }
            yield()
            connection.send(refusalOf(SUBSCRIBE, channels.last().text))
            refused.await().failure.shouldBeInstanceOf<ClientFailure.Server>()
            yield()
            connection.posted.last() shouldBe listOf(UNSUBSCRIBE) + channels.dropLast(1).map(Key::text)
        }

        test("are told apart after a reconnect, which subscribes every flow on its own") {
            val first = ScriptedConnection()
            val second = ScriptedConnection()
            val pubSub = pubSubOf(connected(first, second)) { backoff = fixed(1.seconds) }
            val news = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            val sport = async {
                shouldThrow<SubscriptionRefusedException> { pubSub.subscribe(listOf(SPORT_KEY)).first() }
            }
            yield()
            first.hangUp()
            delay(1.minutes)
            second.posted shouldBe listOf(listOf(SUBSCRIBE, NEWS), listOf(SUBSCRIBE, SPORT))
            second.send(refusalOf(SUBSCRIBE, SPORT))
            second.send(push(MESSAGE, NEWS, HELLO))

            news.await() shouldBe NEWS_MESSAGE
            sport.await().failure.shouldBeInstanceOf<ClientFailure.Server>()
            second.isClosed shouldBe false
        }

        test("ignore a refusal of a command that subscribes nothing") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))
            val news = async { pubSub.subscribe(listOf(NEWS_KEY)).first() }
            yield()
            connection.send(refusalOf(UNSUBSCRIBE, NEWS))
            connection.send(Reply.Push(listOf(Reply.Error(NO_PERMISSION))))
            connection.send(push(MESSAGE, NEWS, HELLO))
            news.await() shouldBe NEWS_MESSAGE
        }
    }

    context("the backoff").config(coroutineTestScope = true) {
        test("grows while connections close right after they opened") {
            val opened = mutableListOf<Long>()
            val pubSub = pubSubOf(
                PushConnector {
                    opened += testScheduler.currentTime
                    val connection = ScriptedConnection()
                    connection.hangUp()
                    Outcome.Success(connection)
                },
            ) { backoff = exponential(initial = 100.milliseconds, maximum = 10.seconds) }
            backgroundScope.launch { pubSub.subscribe(listOf(NEWS_KEY)).toList() }
            delay(1.minutes)
            val pauses = opened.zipWithNext { earlier, later -> later - earlier }.take(PAUSES)
            pauses.size shouldBe PAUSES
            pauses.zipWithNext().forEach { (shorter, longer) -> longer shouldBeGreaterThan shorter }
        }

        test("starts over once the server confirmed a subscription") {
            val opened = mutableListOf<Long>()
            val pubSub = pubSubOf(
                PushConnector {
                    opened += testScheduler.currentTime
                    val connection = ScriptedConnection()
                    connection.send(push(SUBSCRIBE.lowercase(), NEWS))
                    connection.hangUp()
                    Outcome.Success(connection)
                },
            ) { backoff = exponential(initial = 100.milliseconds, maximum = 10.seconds) }
            backgroundScope.launch { pubSub.subscribe(listOf(NEWS_KEY)).toList() }
            delay(1.minutes)
            val pauses = opened.zipWithNext { earlier, later -> later - earlier }.take(PAUSES)
            pauses.distinct().size shouldBe 1
        }
    }

    context("closing").config(coroutineTestScope = true) {
        test("works before anything was subscribed") {
            val pubSub = pubSubOf(connected())

            pubSub.close()

            pubSub.state.value shouldBe PubSubState.Closed
        }

        test("completes every subscription and refuses new ones") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection))

            val collector = async { pubSub.subscribe(listOf(NEWS_KEY)).toList() }
            delay(1.seconds)
            pubSub.toString() shouldBe "PubSub(Subscribed, 1 subscribers)"
            pubSub.close()
            pubSub.close()

            collector.await() shouldBe emptyList()
            pubSub.subscribe(listOf(NEWS_KEY)).toList() shouldBe emptyList()
            pubSub.state.value shouldBe PubSubState.Closed
            connection.isClosed shouldBe true
            pubSub.toString() shouldContain "Closed"
        }

        test("closes a connection that opens while it closes") {
            val connection = ScriptedConnection()
            val targets = mutableListOf<PubSub>()
            val pubSub = pubSubOf(
                PushConnector {
                    targets.forEach { target -> target.close() }
                    Outcome.Success(connection)
                },
            )
            targets += pubSub

            pubSub.subscribe(listOf(NEWS_KEY)).toList() shouldBe emptyList()

            connection.isClosed shouldBe true
            connection.posted shouldBe emptyList()
        }
    }

    context("the subscriber count").config(coroutineTestScope = true) {
        test("counts the flows that are subscribed") {
            val registry = meterRegistry()
            val pubSub = pubSubOf(connected(ScriptedConnection())) { meters = registry }

            val collector = async { pubSub.subscribe(listOf(NEWS_KEY)).toList() }
            yield()

            registry.valueOf(Meters.SUBSCRIBERS) shouldBe 1.0
            pubSub.close()
            collector.await() shouldBe emptyList()
            registry.valueOf(Meters.SUBSCRIBERS) shouldBe 0.0
        }
    }

    context("slow subscribers").config(coroutineTestScope = true) {
        test("lose the latest messages beyond their buffer and are counted") {
            val connection = ScriptedConnection()
            val registry = meterRegistry()
            val pubSub = pubSubOf(connected(connection)) {
                bufferCapacity = 1
                overflow = Overflow.DropLatest
                meters = registry
            }
            val collector = async {
                val slow = pubSub.subscribe(listOf(NEWS_KEY)).onEach { delay(1.seconds) }
                slow.take(2).toList()
            }
            delay(1.seconds)
            repeat(ATTEMPTS) { connection.send(push(MESSAGE, NEWS, HELLO)) }
            delay(1.minutes)

            collector.await().size shouldBe 2
            registry.valueOf(Meters.DROPPED) shouldBe 1.0
        }

        test("lose messages beyond their buffer without meters") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection)) {
                bufferCapacity = 1
                overflow = Overflow.DropLatest
            }
            val collector = async {
                val slow = pubSub.subscribe(listOf(NEWS_KEY)).onEach { delay(1.seconds) }
                slow.take(2).toList()
            }
            delay(1.seconds)
            repeat(ATTEMPTS) { connection.send(push(MESSAGE, NEWS, HELLO)) }
            delay(1.minutes)

            collector.await() shouldBe List(2) { NEWS_MESSAGE }
        }

        test("lose the oldest messages beyond their buffer and are counted") {
            val connection = ScriptedConnection()
            val registry = meterRegistry()
            val pubSub = pubSubOf(connected(connection)) {
                bufferCapacity = 1
                meters = registry
            }

            val collector = async {
                val slow = pubSub.subscribe(listOf(NEWS_KEY)).onEach { delay(1.seconds) }
                slow.take(2).toList()
            }
            delay(1.seconds)
            repeat(ATTEMPTS) { connection.send(push(MESSAGE, NEWS, HELLO)) }
            delay(1.minutes)

            collector.await().size shouldBe 2
            registry.valueOf(Meters.DROPPED) shouldBe 1.0
        }
    }
})
