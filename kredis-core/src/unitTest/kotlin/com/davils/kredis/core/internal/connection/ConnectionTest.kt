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

package com.davils.kredis.core.internal.connection

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Limits
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.connection.HeartbeatBuilder
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.ScriptedChannel
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.fixture.push
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.reply.Reply
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration.Companion.seconds

private const val MESSAGE: String = "message"
private const val DROPPED: String = "dropped"
private const val UNANSWERED: Int = 16
private const val NO_PERMISSION: String = "NOPERM this user has no permissions to access one of the channels"
private const val SUBSCRIBE: String = "SUBSCRIBE"
private const val MOST_ATTRIBUTES: Int = 100_000
private const val ATTRIBUTE_RUNS: Int = 12
private const val MANY_PUSHES: Int = 2_000
private const val LARGE_PUSH: Int = 16 * 1_024
private const val PUSH_BUDGET: Long = 256L * 1_024
private val CRLF: String = charArrayOf('\r', '\n').concatToString()

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.connectionOf(
    channel: TransportChannel,
    recorder: Recorder = Recorder(),
    settings: ConnectionSettings = settingsOf(),
): Connection {
    val connection = Connection(
        id = 1L,
        node = "node:1",
        channel = channel,
        settings = settings,
        timeSource = testScheduler.timeSource,
        listener = recorder,
        diagnostics = Diagnostics(isEnabled = true),
    )
    connection.start(backgroundScope)
    return connection
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTest : FunSpec({
    context("a connection").config(coroutineTestScope = true) {
        test("answers many callers in the order they wrote") {
            val channel = ScriptedChannel(ScriptedServer { command -> listOf(bulk(command[1])) })
            val connection = connectionOf(channel)
            val first = async { connection.single(Frame.of("ECHO", "a")) }
            val second = async { connection.single(Frame.of("ECHO", "b")) }
            first.await() shouldBe Outcome.Success(bulk("a"))
            second.await() shouldBe Outcome.Success(bulk("b"))
            connection.outstanding shouldBe 0
        }

        test("hands push messages to their own channel") {
            val channel = ScriptedChannel(ScriptedServer { listOf(push(bulk(MESSAGE)), bulk("reply")) })
            val connection = connectionOf(channel)
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(bulk("reply"))
            connection.pushes.first() shouldBe push(bulk(MESSAGE))
        }

        test("drops the oldest push nobody reads and counts it") {
            val recorder = Recorder()
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel, recorder, settingsOf(pushCapacity = 1))
            channel.send(push(bulk("1")))
            channel.send(push(bulk("2")))
            yield()
            connection.pushes.first() shouldBe push(bulk("2"))
            recorder.events shouldContain DROPPED
        }

        test("keeps order when a caller left before its reply") {
            val recorder = Recorder()
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel, recorder)
            val gone = async { connection.single(Frame.of("GET", "a")) }
            yield()
            gone.cancel()
            val kept = async { connection.single(Frame.of("GET", "b")) }
            yield()
            channel.send(bulk("for-a"))
            channel.send(bulk("for-b"))
            kept.await() shouldBe Outcome.Success(bulk("for-b"))
            recorder.events shouldContain "orphaned"
        }

        test("breaks on a reply nobody asked for and fails every waiting caller") {
            val recorder = Recorder()
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel, recorder)
            channel.send(bulk("unexpected"))
            yield()
            connection.isOpen shouldBe false
            connection.failure.shouldBeInstanceOf<ClientFailure.Protocol>()
            connection.single(Frame.of("PING")).shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
            channel.isClosed shouldBe true
        }

        test("breaks on a malformed reply and when the server hangs up") {
            val malformed = ScriptedChannel(ScriptedServer { emptyList() })
            val first = connectionOf(malformed)
            val waiting = async { first.single(Frame.of("PING")) }
            yield()
            malformed.sendRaw("?\r\n")
            waiting.await().failsWith<ClientFailure.Protocol>()
            val hung = ScriptedChannel(ScriptedServer { emptyList() })
            val second = connectionOf(hung)
            val pending = async { second.single(Frame.of("PING")) }
            yield()
            hung.hangUp()
            pending.await().shouldBeInstanceOf<Outcome.Failure<ClientFailure>>().failure shouldBe
                ClientFailure.Connection(Phase.Reply, "the scripted server hung up")
        }

        test("fails a write the transport refused") {
            val server = ScriptedServer()
            server.isWriteFailing = true
            val connection = connectionOf(ScriptedChannel(server))
            connection
                .single(Frame.of("PING"))
                .failsWith<ClientFailure.Connection>()
                .phase shouldBe Phase.Write
            connection.post(listOf(Frame.of("PING"))).shouldBeInstanceOf<Outcome.Failure<ClientFailure>>()
        }

        test("breaks when the transport refuses a post") {
            val recorder = Recorder()
            val server = ScriptedServer()
            server.isWriteFailing = true
            val channel = ScriptedChannel(server)
            val connection = connectionOf(channel, recorder)
            connection.post(listOf(Frame.of(SUBSCRIBE, "c"))) shouldBe Outcome.Failure(
                ClientFailure.Connection(Phase.Write, "the scripted server refused the write"),
            )
            connection.isOpen shouldBe false
            channel.isClosed shouldBe true
            recorder.events.single() shouldBe "lost:Connection(phase=Write)"
        }

        test("reads with one reader however often it is started") {
            val channel = ScriptedChannel(ScriptedServer())
            val connection = connectionOf(channel)
            connection.start(backgroundScope)
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(Reply.Status("PONG"))
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(Reply.Status("PONG"))
            connection.isOpen shouldBe true
        }

        test("closes before it was ever started and then knows no protocol") {
            val channel = ScriptedChannel(ScriptedServer())
            val connection = Connection(
                id = 2L,
                node = "node:2",
                channel = channel,
                settings = settingsOf(pushCapacity = 1),
                timeSource = testScheduler.timeSource,
                listener = Recorder(),
                diagnostics = Diagnostics(isEnabled = false),
            )
            connection.protocol shouldBe null
            connection.close()
            channel.isClosed shouldBe true
            connection.failure shouldBe ClientFailure.Closed
        }

        test("sends no heartbeat over a closed connection") {
            val server = ScriptedServer()
            val connection = connectionOf(ScriptedChannel(server))
            connection.close()
            testScheduler.advanceTimeBy(HeartbeatBuilder.DEFAULT_INTERVAL + 1.seconds)
            connection.beat(HeartbeatBuilder().build())
            server.names shouldBe emptyList()
        }

        test("turns the arrays of Pub/Sub into pushes once it carries subscriptions") {
            val channel = ScriptedChannel(ScriptedServer { command -> listOf(bulk(command.first())) })
            val connection = connectionOf(channel)
            connection.subscribe()
            channel.send(Reply.Elements(listOf(bulk(MESSAGE), bulk("news"), bulk("hello"))))
            connection.pushes.first() shouldBe push(bulk(MESSAGE), bulk("news"), bulk("hello"))
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(bulk("PING"))
            channel.send(Reply.Elements(listOf(bulk("other"))))
            yield()
            connection.isOpen shouldBe false
        }

        test("posts commands whose answers come as pushes") {
            val server = ScriptedServer { emptyList() }
            val connection = connectionOf(ScriptedChannel(server))
            connection.post(listOf(Frame.of(SUBSCRIBE, "c"))) shouldBe Outcome.Success(Unit)
            yield()
            server.names shouldBe listOf(SUBSCRIBE)
            connection.close()
            connection.post(listOf(Frame.of("PING"))) shouldBe Outcome.Failure(ClientFailure.Closed)
        }

        test("pings a quiet connection and closes it when the ping is not answered") {
            val server = ScriptedServer { emptyList() }
            val connection = connectionOf(ScriptedChannel(server))
            val heartbeat = HeartbeatBuilder().build()
            connection.beat(heartbeat)
            server.names shouldBe emptyList()
            testScheduler.advanceTimeBy(HeartbeatBuilder.DEFAULT_INTERVAL + 1.seconds)
            connection.beat(heartbeat)
            server.names shouldBe listOf("PING")
            connection.isOpen shouldBe false
            connection.failure.shouldBeInstanceOf<ClientFailure.Timeout>()
        }

        test("breaks with a protocol failure on a push nobody listens to and keeps nothing of it") {
            val recorder = Recorder()
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel, recorder, settingsOf(isListened = false))
            channel.send(push(bulk(MESSAGE)))
            yield()
            connection.failure.shouldBeInstanceOf<ClientFailure.Protocol>()
            connection.bufferedBytes shouldBe 0L
            channel.isClosed shouldBe true
        }

        test("keeps no more bytes of pushes than its budget, however many arrive") {
            val recorder = Recorder()
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val settings = settingsOf(pushCapacity = Limits.MAX_PUSH_CAPACITY, pushBytes = PUSH_BUDGET)
            val connection = connectionOf(channel, recorder, settings)
            repeat(MANY_PUSHES) { index ->
                channel.send(push(bulk(index.toString()), Reply.Bulk(ByteString(ByteArray(LARGE_PUSH)))))
                yield()
                connection.bufferedBytes shouldBeLessThanOrEqual PUSH_BUDGET
            }
            val kept = connection.pushes.take(connection.bufferedBytes.toInt() / LARGE_PUSH).toList()
            kept.last().elements.first() shouldBe bulk((MANY_PUSHES - 1).toString())
            recorder.events.count { event -> event == DROPPED } shouldBe MANY_PUSHES - kept.size
            connection.isOpen shouldBe true
        }

        test("drops a push larger than its budget at once") {
            val recorder = Recorder()
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel, recorder, settingsOf(pushBytes = LARGE_PUSH.toLong()))
            channel.send(push(Reply.Bulk(ByteString(ByteArray(LARGE_PUSH)))))
            channel.send(push(bulk(MESSAGE)))
            connection.pushes.first() shouldBe push(bulk(MESSAGE))
            recorder.events.toList() shouldBe listOf(DROPPED)
            connection.bufferedBytes shouldBe 0L
        }

        test("breaks with a protocol failure on attributes in a row instead of overflowing its stack") {
            checkAll(ATTRIBUTE_RUNS, Arb.int(2..MOST_ATTRIBUTES)) { count ->
                val channel = ScriptedChannel(ScriptedServer { emptyList() })
                val connection = connectionOf(channel)
                val waiting = async { connection.single(Frame.of("GET", "a")) }
                yield()
                channel.sendRaw("|0$CRLF".repeat(count) + "+OK$CRLF")
                waiting.await().failsWith<ClientFailure.Protocol>()
                connection.failure.shouldBeInstanceOf<ClientFailure.Protocol>()
                channel.isClosed shouldBe true
            }
        }

        test("reads a reply after a single attribute") {
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel)
            val waiting = async { connection.single(Frame.of("GET", "a")) }
            yield()
            channel.sendRaw("|1$CRLF+ttl$CRLF:3$CRLF+OK$CRLF")
            waiting.await() shouldBe Outcome.Success(Reply.Status("OK"))
            connection.isOpen shouldBe true
        }

        test("breaks with a protocol failure when reading throws") {
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(FailingRead({ IllegalStateException("broken") }, channel))
            connection.single(Frame.of("GET", "a")).failsWith<ClientFailure.Protocol>()
            connection.failure.shouldBeInstanceOf<ClientFailure.Protocol>()
            channel.isClosed shouldBe true
        }

        test("breaks before an error of the virtual machine leaves the reader") {
            val escaped = CompletableDeferred<Throwable>()
            val handler = CoroutineExceptionHandler { _, thrown -> escaped.complete(thrown) }
            val scope = CoroutineScope(SupervisorJob() + handler + UnconfinedTestDispatcher(testScheduler))
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = Connection(
                id = 3L,
                node = "node:3",
                channel = FailingRead(::StackOverflowError, channel),
                settings = settingsOf(pushCapacity = 1),
                timeSource = testScheduler.timeSource,
                listener = Recorder(),
                diagnostics = Diagnostics(isEnabled = false),
            )
            connection.start(scope)
            escaped.await().shouldBeInstanceOf<StackOverflowError>()
            connection.failure.shouldBeInstanceOf<ClientFailure.Protocol>()
            channel.isClosed shouldBe true
        }

        test("hands a refused subscription to its listener and stays open") {
            val channel = ScriptedChannel(ScriptedServer { listOf(error(NO_PERMISSION)) })
            val connection = connectionOf(channel)
            connection.subscribe()
            connection.post(listOf(Frame.of(SUBSCRIBE, "a", "b"))) shouldBe Outcome.Success(Unit)
            connection.pushes.first() shouldBe push(error(NO_PERMISSION), bulk(SUBSCRIBE), bulk("a"), bulk("b"))
            connection.isOpen shouldBe true
            connection.outstanding shouldBe 0
        }

        test("keeps a refused subscription away from a ping that waits behind it") {
            val refusal = listOf(error(NO_PERMISSION))
            val server = ScriptedServer { command -> refusal.takeIf { command.first() == SUBSCRIBE }.orEmpty() }
            val channel = ScriptedChannel(server)
            val connection = connectionOf(channel)
            connection.subscribe()
            connection.post(listOf(Frame.of(SUBSCRIBE, "a")))
            val ping = async { connection.single(Frame.of("PING")) }
            yield()
            channel.send(Reply.Status("PONG"))
            ping.await() shouldBe Outcome.Success(Reply.Status("PONG"))
            connection.pushes.first() shouldBe push(error(NO_PERMISSION), bulk(SUBSCRIBE), bulk("a"))
            connection.isOpen shouldBe true
        }

        test("answers a ping after the confirmations of the subscriptions before it") {
            val server = ScriptedServer { command ->
                val confirmations = command.drop(1).mapIndexed { index, topic ->
                    push(bulk("subscribe"), bulk(topic), integer(index + 1L))
                }
                confirmations.takeIf { command.first() == SUBSCRIBE }
            }
            val connection = connectionOf(ScriptedChannel(server))
            connection.subscribe()
            connection.post(listOf(Frame.of(SUBSCRIBE, "a", "b")))
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(Reply.Status("PONG"))
            connection.outstanding shouldBe 0
            connection.isOpen shouldBe true
        }

        test("passes over a subscription whose confirmations never came to answer the next caller") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == SUBSCRIBE } }
            val connection = connectionOf(ScriptedChannel(server))
            connection.subscribe()
            connection.post(listOf(Frame.of(SUBSCRIBE, "a")))
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(Reply.Status("PONG"))
            connection.outstanding shouldBe 0
        }

        test("still breaks on an error nobody asked for") {
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel)
            connection.subscribe()
            channel.send(error(NO_PERMISSION))
            yield()
            connection.failure.shouldBeInstanceOf<ClientFailure.Protocol>()
        }

        test("fails its waiting callers as closed when the scope of its reader ends") {
            val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = Connection(
                id = 4L,
                node = "node:4",
                channel = channel,
                settings = settingsOf(),
                timeSource = testScheduler.timeSource,
                listener = Recorder(),
                diagnostics = Diagnostics(isEnabled = false),
            )
            connection.start(scope)
            val waiting = async { connection.single(Frame.of("BLPOP", "q", "0")) }
            yield()
            scope.cancel()
            waiting.await() shouldBe Outcome.Failure(ClientFailure.Closed)
            connection.isOpen shouldBe false
            channel.isClosed shouldBe true
        }

        test("breaks when the server leaves calls in a row unanswered") {
            val connection = connectionOf(ScriptedChannel(ScriptedServer { emptyList() }))
            repeat(UNANSWERED - 1) { withTimeoutOrNull(1.seconds) { connection.single(Frame.of("GET", "a")) } }
            connection.isOpen shouldBe true
            withTimeoutOrNull(1.seconds) { connection.single(Frame.of("GET", "a")) }
            val failure = connection.failure.shouldBeInstanceOf<ClientFailure.Connection>()
            failure.phase shouldBe Phase.Reply
        }

        test("counts unanswered calls again once the server answers") {
            val channel = ScriptedChannel(ScriptedServer { emptyList() })
            val connection = connectionOf(channel)
            repeat(UNANSWERED - 1) { withTimeoutOrNull(1.seconds) { connection.single(Frame.of("GET", "a")) } }
            channel.send(bulk("late"))
            repeat(UNANSWERED - 1) { withTimeoutOrNull(1.seconds) { connection.single(Frame.of("GET", "a")) } }
            connection.isOpen shouldBe true
        }

        test("keeps what the handshake negotiated") {
            val connection = connectionOf(ScriptedChannel(ScriptedServer()))
            val info = ServerInfo(
                version = "8",
                mode = "standalone",
                role = "master",
                protocol = Protocol.Resp3,
            )
            connection.negotiate(info)
            connection.info shouldBe info
            connection.protocol shouldBe Protocol.Resp3
            connection.single(Frame.of("PING")) shouldBe Outcome.Success(Reply.Status("PONG"))
        }
    }
})
