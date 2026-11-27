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

import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.pubsub.fixture.REFUSED
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain

private const val CHANNEL: String = "secret-channel"
private const val PAYLOAD: String = "secret-payload"
private const val PATTERN: String = "secret-*"
private const val CLIENT: String = "orders"
private const val OTHER: String = "billing"

private val CHANNEL_KEY: Key = Key.of(CHANNEL)
private val PAYLOAD_VALUE: Value = Value.of(PAYLOAD)
private val OTHER_KEY: Key = Key.of(OTHER)

class ValuesTest : FunSpec({
    context("a message") {
        test("shows neither its channel, its pattern nor its payload") {
            val messages = listOf(
                Message.Published(CHANNEL_KEY, PAYLOAD_VALUE),
                Message.Matched(PATTERN, CHANNEL_KEY, PAYLOAD_VALUE),
                Message.Sharded(CHANNEL_KEY, PAYLOAD_VALUE),
            )

            messages.forEach { message ->
                message.toString() shouldNotContain CHANNEL
                message.toString() shouldNotContain PAYLOAD
                message.toString() shouldNotContain PATTERN
            }
            messages[0].toString() shouldBe "Published(channel=Key(14 bytes), payload=Value(14 bytes))"
        }

        test("equals a message of the same kind and content") {
            val published = Message.Published(CHANNEL_KEY, PAYLOAD_VALUE)
            val matched = Message.Matched(PATTERN, CHANNEL_KEY, PAYLOAD_VALUE)
            val sharded = Message.Sharded(CHANNEL_KEY, PAYLOAD_VALUE)

            Message.Published(CHANNEL_KEY, PAYLOAD_VALUE) shouldBe published
            Message.Published(CHANNEL_KEY, PAYLOAD_VALUE).hashCode() shouldBe published.hashCode()
            Message.Published(OTHER_KEY, PAYLOAD_VALUE) shouldNotBe published
            Message.Published(CHANNEL_KEY, Value.of(OTHER)) shouldNotBe published
            Message.Sharded(CHANNEL_KEY, PAYLOAD_VALUE) shouldBe sharded
            Message.Sharded(CHANNEL_KEY, PAYLOAD_VALUE).hashCode() shouldBe sharded.hashCode()
            Message.Sharded(OTHER_KEY, PAYLOAD_VALUE) shouldNotBe sharded
            Message.Sharded(CHANNEL_KEY, Value.of(OTHER)) shouldNotBe sharded
            Message.Matched(PATTERN, CHANNEL_KEY, PAYLOAD_VALUE) shouldBe matched
            Message.Matched(PATTERN, CHANNEL_KEY, PAYLOAD_VALUE).hashCode() shouldBe matched.hashCode()
            Message.Matched(OTHER, CHANNEL_KEY, PAYLOAD_VALUE) shouldNotBe matched
            Message.Matched(PATTERN, OTHER_KEY, PAYLOAD_VALUE) shouldNotBe matched
            Message.Matched(PATTERN, CHANNEL_KEY, Value.of(OTHER)) shouldNotBe matched
            published shouldNotBe sharded
            sharded shouldNotBe published
            matched shouldNotBe published
        }
    }

    context("an event") {
        test("equals an event of the same kind and content and names no topic") {
            val events = listOf(
                PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = false),
                PubSubEvent.ConnectFailed(CLIENT, REFUSED),
                PubSubEvent.ConnectionLost(CLIENT, null),
                PubSubEvent.Unsupported(CLIENT, Protocol.Resp2),
                PubSubEvent.Closed(CLIENT),
            )
            val same = listOf(
                PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = false),
                PubSubEvent.ConnectFailed(CLIENT, REFUSED),
                PubSubEvent.ConnectionLost(CLIENT, null),
                PubSubEvent.Unsupported(CLIENT, Protocol.Resp2),
                PubSubEvent.Closed(CLIENT),
            )
            val others = listOf(
                PubSubEvent.Subscribed(client = OTHER, topics = 1, isResubscribed = false),
                PubSubEvent.ConnectFailed(OTHER, REFUSED),
                PubSubEvent.ConnectionLost(OTHER, null),
                PubSubEvent.Unsupported(OTHER, Protocol.Resp2),
                PubSubEvent.Closed(OTHER),
            )

            events shouldBe same
            events.map(Any::hashCode) shouldBe same.map(Any::hashCode)
            events.zip(others).forEach { (event, other) -> event shouldNotBe other }
            events.forEach { event -> event.client shouldBe CLIENT }
            events.map(Any::toString) shouldBe listOf(
                "Subscribed(client=orders, topics=1, isResubscribed=false)",
                "ConnectFailed(client=orders, failure=Connection(phase=Connect))",
                "ConnectionLost(client=orders, failure=none)",
                "Unsupported(client=orders, protocol=Resp2)",
                "Closed(client=orders)",
            )
        }

        test("differs in every field") {
            val subscribed = PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = false)

            PubSubEvent.Subscribed(client = CLIENT, topics = 2, isResubscribed = false) shouldNotBe subscribed
            PubSubEvent.Subscribed(client = CLIENT, topics = 1, isResubscribed = true) shouldNotBe subscribed
            PubSubEvent.ConnectFailed(
                CLIENT,
                ClientFailure.Closed,
            ) shouldNotBe PubSubEvent.ConnectFailed(CLIENT, REFUSED)
            PubSubEvent.ConnectionLost(CLIENT, REFUSED) shouldNotBe PubSubEvent.ConnectionLost(CLIENT, null)
            PubSubEvent.Unsupported(CLIENT, null) shouldNotBe PubSubEvent.Unsupported(CLIENT, Protocol.Resp2)
            PubSubEvent.Unsupported(CLIENT, null).toString() shouldBe "Unsupported(client=orders, protocol=none)"
            PubSubEvent.ConnectionLost(CLIENT, REFUSED).toString() shouldBe
                "ConnectionLost(client=orders, failure=Connection(phase=Connect))"
            PubSubEvent.Unsupported(CLIENT, null).hashCode() shouldBe PubSubEvent.Unsupported(CLIENT, null).hashCode()
            PubSubEvent.ConnectionLost(CLIENT, REFUSED).hashCode() shouldBe
                PubSubEvent.ConnectionLost(CLIENT, REFUSED).hashCode()
            PubSubEvent.Closed(CLIENT) shouldNotBe subscribed
            subscribed shouldNotBe PubSubEvent.Closed(CLIENT)
            PubSubEvent.ConnectFailed(CLIENT, REFUSED) shouldNotBe subscribed
            PubSubEvent.ConnectionLost(CLIENT, null) shouldNotBe subscribed
            PubSubEvent.Unsupported(CLIENT, null) shouldNotBe subscribed
            PubSubEvent.Unsupported(CLIENT, null).toString() shouldBe "Unsupported(client=orders, protocol=none)"
            PubSubEvent.ConnectionLost(CLIENT, REFUSED).toString() shouldBe
                "ConnectionLost(client=orders, failure=Connection(phase=Connect))"
        }
    }
})
