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

import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Docker
import com.davils.kredis.fixture.server.Servers
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PAYLOAD: String = "hello"
private const val MESSAGES: Int = 2

private val names = generateSequence(1) { index -> index + 1 }.iterator()

private fun unique(prefix: String): Key = Key.of("$prefix-${names.next()}-${System.nanoTime()}")

private suspend fun <T> Client.valueOf(command: Command<T>): T? = (execute(command) as? Outcome.Success)?.value

private suspend fun subscribed(client: Client, channel: Key) = withTimeout(10.seconds) {
    var isSubscribed = false
    while (!isSubscribed) {
        val channels = client.valueOf(Publishing.subscribers(listOf(channel)))?.get(channel) ?: 0L
        val patterns = client.valueOf(Publishing.patterns()) ?: 0L
        isSubscribed = channels > 0L && patterns > 0L
        if (!isSubscribed) delay(20.milliseconds)
    }
}

private suspend fun published(client: Client, channel: Key, receivers: Long = 1) = withTimeout(10.seconds) {
    var reached = 0L
    while (reached < receivers) {
        val outcome = client.execute(Publishing.publish(channel, Value.of(PAYLOAD)))
        reached = (outcome as? Outcome.Success)?.value ?: 0L
        if (reached < receivers) delay(20.milliseconds)
    }
}

private const val LIMITED_USER: String = "kredis-limited"
private const val LIMITED_PASSPHRASE: String = "kredis-limited-secret"
private const val OPEN_PREFIX: String = "open"

private val limitedUser: Command<Unit> = command(name = "ACL", decoder = Decoders.ok, subcommand = "SETUSER") {
    listOf(LIMITED_USER, "on", ">$LIMITED_PASSPHRASE", "~*", "&$OPEN_PREFIX-*", "+@all").forEach(::token)
}

class PubSubIntegrationTest : FunSpec({
    context("subscriptions an ACL refuses").config(enabledIf = { Docker.isAvailable }) {
        test("end only the refused flow while the others keep their connection") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val server = Servers.secured()
                val admin = TestClients.secured(owner, server)
                admin.valueOf(limitedUser) shouldBe Unit
                val client = TestClients.secured(owner, server) {
                    credentials(LIMITED_USER, SecretText.of(LIMITED_PASSPHRASE))
                }
                val recorder = EventRecorder<PubSubEvent>()
                val bus = testEventBus(owner) { topic(PubSubEvent.TOPIC) }
                bus[PubSubEvent.TOPIC].consume("test.recorder") { handle(recorder::record) }
                val messages = pubSub(client, owner) { events = bus }
                val open = unique(OPEN_PREFIX)

                val subscription = messages.subscribe(listOf(open))
                val received = async { subscription.take(MESSAGES).toList() }
                val refused = async {
                    shouldThrow<SubscriptionRefusedException> { messages.subscribe(listOf(unique("closed"))).first() }
                }
                val failure = refused.await().failure
                failure.shouldBeInstanceOf<ClientFailure.Server>().code shouldBe ErrorCode.NoPermission
                published(admin, open)
                published(admin, open)

                received.await().size shouldBe MESSAGES
                messages.state.value shouldBe PubSubState.Subscribed
                val events = recorder.payloads
                events.filterIsInstance<PubSubEvent.Subscribed>().size shouldBe 1
                events.filterIsInstance<PubSubEvent.ConnectionLost>() shouldBe emptyList()
                messages.close()
                client.close()
                admin.close()
                owner.cancel()
            }
        }
    }

    context("subscriptions on a plain server").config(enabledIf = { Docker.isAvailable }) {
        listOf(Protocol.Resp3, Protocol.Resp2).forEach { protocol ->
            test("deliver messages and pattern matches over $protocol") {
                coroutineScope {
                    val owner = CoroutineScope(coroutineContext + Job())
                    val client = TestClients.plain(owner, Servers.plain) { this.protocol = protocol }
                    val messages = pubSub(client, owner)
                    val channel = unique("news")
                    val pattern = "${channel.text}*"

                    val direct = async { messages.subscribe(listOf(channel)).first() }
                    val matched = async { messages.subscribePatterns(listOf(pattern)).first() }
                    subscribed(client, channel)
                    client.valueOf(Publishing.publish(channel, Value.of(PAYLOAD))) shouldBe 2L

                    direct.await() shouldBe Message.Published(channel, Value.of(PAYLOAD))
                    matched.await() shouldBe Message.Matched(pattern, channel, Value.of(PAYLOAD))
                    messages.state.value shouldBe PubSubState.Subscribed
                    messages.close()
                    client.close()
                    owner.cancel()
                }
            }
        }

        test("subscribes again after the server killed the connection") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = TestClients.plain(owner, Servers.plain)
                val messages = pubSub(client, owner) { backoff = fixed(50.milliseconds) }
                val channel = unique("orders")

                val subscription = messages.subscribe(listOf(channel))
                val received = async { subscription.take(MESSAGES).toList() }
                published(client, channel)
                Servers.plain.cli("CLIENT", "KILL", "TYPE", "pubsub")
                published(client, channel)

                received.await().size shouldBe MESSAGES
                messages.close()
                client.close()
                owner.cancel()
            }
        }
    }
})
