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

import com.davils.knot.failure.FailureOrigin
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.RecordingFailures
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.fixture.fake.ThrowingLogger
import com.davils.kredis.pubsub.fixture.CLIENT
import com.davils.kredis.pubsub.fixture.FailingOnce
import com.davils.kredis.pubsub.fixture.ScriptedConnection
import com.davils.kredis.pubsub.fixture.connected
import com.davils.kredis.pubsub.fixture.pubSubOf
import com.davils.kredis.pubsub.fixture.push
import com.davils.kredis.pubsub.internal.PushConnection
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration.Companion.seconds

private const val CHANNEL: String = "channel-4711"
private const val ACTIVE: String = "The subscriptions to Redis are active"
private const val MESSAGES: String = "message"
private const val SUBSCRIPTIONS: String = "subscriptions"
private const val PAYLOAD: String = "payload-4711"
private val KEY: Key = Key.of(CHANNEL)
private val MESSAGE: Message = Message.Published(KEY, Value.of(PAYLOAD))

class BackgroundFailuresTest : FunSpec({
    context("an unexpected failure of the subscriptions").config(coroutineTestScope = true) {
        test("while connecting reaches the handler and the log, and the subscriptions follow a second later") {
            val logger = RecordingLogger()
            val failures = RecordingFailures(backgroundScope)
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(FailingOnce(connected(connection)) { error(PAYLOAD) }) {
                this.logger = logger
                this.failures = failures.handler
            }
            val received = async { pubSub.subscribe(listOf(KEY)).first() }
            val failure = failures.next()
            failure.origin shouldBe FailureOrigin.Component(kind = "redis-pubsub-subscriptions", name = CLIENT)
            failure.cause.message shouldBe PAYLOAD
            pubSub.state.value shouldBe PubSubState.Connecting
            delay(2.seconds)
            connection.send(push(MESSAGES, CHANNEL, PAYLOAD))
            received.await() shouldBe MESSAGE
            pubSub.close()
            logger.failuresIn(SUBSCRIPTIONS).size shouldBe 1
            logger.messages shouldContain ACTIVE
            listOf(CHANNEL, PAYLOAD).forEach { secret -> logger.text shouldNotContain secret }
        }

        test("while listening is reported and followed by a new subscription") {
            val logger = RecordingLogger()
            val broken = ScriptedConnection()
            val throwing = object : PushConnection by broken {
                override val pushes = flow<Reply.Push> { error("a reader that throws") }
            }
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(FailingOnce(connected(connection)) { throwing }) { this.logger = logger }
            val received = async { pubSub.subscribe(listOf(KEY)).first() }
            delay(2.seconds)
            connection.send(push(MESSAGES, CHANNEL, PAYLOAD))
            received.await() shouldBe MESSAGE
            broken.isClosed shouldBe true
            logger.failuresIn(SUBSCRIPTIONS).size shouldBe 1
            val active = logger.records.filter { record -> record.message == ACTIVE }
            active.map { record -> record.fields["resubscribed"] } shouldBe listOf("false", "true")
        }
    }

    context("a logger that throws").config(coroutineTestScope = true) {
        test("never breaks the subscriptions") {
            val connection = ScriptedConnection()
            val pubSub = pubSubOf(connected(connection)) { logger = ThrowingLogger() }
            val received = async { pubSub.subscribe(listOf(KEY)).first() }
            delay(1.seconds)
            connection.send(push(MESSAGES, CHANNEL, PAYLOAD))
            received.await() shouldBe MESSAGE
        }
    }
})
