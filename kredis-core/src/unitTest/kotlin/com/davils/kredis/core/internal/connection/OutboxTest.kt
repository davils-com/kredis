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
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.fixture.ScriptedChannel
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ThrowingChannel
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.transport.TransportChannel
import com.davils.kredis.core.internal.transport.fixture.TlsPeers
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.Duration.Companion.seconds

private const val CALLERS: Int = 64
private const val MAX_BATCH_FRAMES: Int = 1_024
private const val CAPPED_VALUE: Int = 4_073
private const val FRAMES_PER_BATCH: Int = 4
private const val PIPELINED: Int = 3
private const val TLS_WRITES: Int = 3
private const val LARGE_VALUE: Int = 10_000
private const val MAX_CALLERS: Int = 40
private const val MAX_STEPS: Int = 60
private const val MAX_PAYLOAD: Int = 6_000
private const val ECHO: String = "ECHO"
private const val SUBSCRIBE: String = "SUBSCRIBE"
private const val ORPHANED: String = "orphaned"
private const val FIRST: String = "a"
private const val SECOND: String = "b"
private const val THIRD: String = "c"
private const val FOURTH: String = "d"
private const val TOPIC: String = "news"
private const val LEFT: String = "p"
private const val RIGHT: String = "q"
private const val WITHDRAWN: Int = 2
private const val REFUSED_CALLERS: Int = 2
private const val REFUSED: String = "the scripted server refused the write"

private const val THROWN: String = "the transport failed while it wrote"

private val LIMITS = ReplyLimitsBuilder().build()

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.connectionOf(
    channel: TransportChannel,
    recorder: Recorder = Recorder(),
    isStarted: Boolean = true,
): Connection {
    val connection = Connection(
        id = 1L,
        node = "node:1",
        channel = channel,
        settings = settingsOf(pushCapacity = 1, limits = LIMITS),
        timeSource = testScheduler.timeSource,
        listener = recorder,
        diagnostics = Diagnostics(isEnabled = true),
    )
    if (isStarted) connection.start(backgroundScope)
    return connection
}

private fun echoing(refused: (List<String>) -> Boolean = { false }): ScriptedServer =
    ScriptedServer(refused = refused) { command -> listOf(bulk(command.last())) }

private fun echo(text: String): Frame = Frame.of(ECHO, text)

private fun answered(text: String): Outcome<Reply, ClientFailure> = Outcome.Success(bulk(text))

private fun Channel<Unit>.open(permits: Int) {
    repeat(permits) { trySend(Unit) }
}

private fun TestScope.echoes(
    connection: Connection,
    texts: List<String>,
): List<Deferred<Outcome<Reply, ClientFailure>>> = texts.map { text -> async { connection.single(echo(text)) } }

private fun piecesOf(prefix: String): List<String> = List(PIPELINED) { index -> "$prefix$index" }

private fun pipeline(prefix: String): List<Frame> = piecesOf(prefix).map(::echo)

private fun answers(prefix: String): List<Outcome<Reply, ClientFailure>> = piecesOf(prefix).map(::answered)

private fun indexOf(text: String): Int = text.substringBefore(':').toInt()

private fun textOf(index: Int, size: Int): String = "$index:" + "x".repeat(size)

private fun echoed(server: ScriptedServer): List<String> = server.commands.map { command -> command.last() }

@OptIn(ExperimentalCoroutinesApi::class)
class OutboxTest : FunSpec({
    context("a write that never finishes").config(coroutineTestScope = true) {
        test("breaks the connection once its deadline passed") {
            val recorder = Recorder()
            val channel = ScriptedChannel(echoing(), gate = Channel())
            val connection = Connection(
                id = 2L,
                node = "node:2",
                channel = channel,
                settings = settingsOf(writeTimeout = 1.seconds),
                timeSource = testScheduler.timeSource,
                listener = recorder,
                diagnostics = Diagnostics(isEnabled = true),
            )
            connection.start(backgroundScope)
            val waiting = async { connection.single(echo(FIRST)) }
            testScheduler.advanceTimeBy(2.seconds)
            waiting.await() shouldBe Outcome.Failure(
                ClientFailure.Connection(Phase.Write, "the transport did not finish a write in time"),
            )
            connection.isOpen shouldBe false
            channel.isClosed shouldBe true
        }
    }

    context("coalescing the frames of concurrent callers").config(coroutineTestScope = true) {
        test("writes the frames that queued behind a write in one write and answers every caller its own reply") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val channel = ScriptedChannel(echoing(), gate = gate)
            val connection = connectionOf(channel)
            val texts = List(CALLERS) { index -> index.toString() }
            val calls = echoes(connection, texts)
            testScheduler.runCurrent()
            gate.open(CALLERS)
            calls.awaitAll() shouldBe texts.map(::answered)
            channel.writes shouldBe listOf(1, CALLERS - 1)
            connection.outstanding shouldBe 0
        }

        test("puts at most the frame limit into one write") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val channel = ScriptedChannel(echoing(), gate = gate)
            val connection = connectionOf(channel)
            val texts = List(MAX_BATCH_FRAMES + 2) { index -> index.toString() }
            val calls = texts.map { text -> async { connection.single(Frame.of(text)) } }
            testScheduler.runCurrent()
            gate.open(texts.size)
            calls.awaitAll() shouldBe texts.map(::answered)
            channel.writes shouldBe listOf(1, MAX_BATCH_FRAMES, 1)
        }

        test("puts at most the byte limit into one write and writes a larger submission whole") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val channel = ScriptedChannel(echoing(), gate = gate)
            val connection = connectionOf(channel)
            val capped = "c".repeat(CAPPED_VALUE)
            val first = async { connection.single(echo(FIRST)) }
            val calls = echoes(connection, List(FRAMES_PER_BATCH + 1) { capped })
            testScheduler.runCurrent()
            gate.open(CALLERS)
            first.await() shouldBe answered(FIRST)
            calls.awaitAll() shouldBe List(FRAMES_PER_BATCH + 1) { answered(capped) }
            val whole = connection.exchange(List(FRAMES_PER_BATCH + 1) { echo(capped) })
            whole shouldBe List(FRAMES_PER_BATCH + 1) { answered(capped) }
            channel.writes shouldBe listOf(1, FRAMES_PER_BATCH, 1, FRAMES_PER_BATCH + 1)
        }

        test("keeps the frames of a pipeline together between concurrent callers") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val server = echoing()
            val connection = connectionOf(ScriptedChannel(server, gate = gate))
            val first = async { connection.single(echo(FIRST)) }
            val left = async { connection.exchange(pipeline(LEFT)) }
            val middle = async { connection.single(echo(SECOND)) }
            val right = async { connection.exchange(pipeline(RIGHT)) }
            testScheduler.runCurrent()
            gate.open(CALLERS)
            first.await() shouldBe answered(FIRST)
            left.await() shouldBe answers(LEFT)
            middle.await() shouldBe answered(SECOND)
            right.await() shouldBe answers(RIGHT)
            echoed(server) shouldBe listOf(FIRST) + piecesOf(LEFT) + SECOND + piecesOf(RIGHT)
        }
    }

    context("cancelling a caller in the middle of a batch").config(coroutineTestScope = true) {
        test("withdraws a caller cancelled before its frame was taken, so nothing of it reaches the server") {
            val recorder = Recorder()
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val server = echoing()
            val channel = ScriptedChannel(server, gate = gate)
            val connection = connectionOf(channel, recorder)
            val calls = echoes(connection, listOf(FIRST, SECOND, THIRD, FOURTH))
            testScheduler.runCurrent()
            calls[WITHDRAWN].cancel()
            gate.open(CALLERS)
            val kept = calls.filterIndexed { index, _ -> index != WITHDRAWN }
            kept.awaitAll() shouldBe listOf(FIRST, SECOND, FOURTH).map(::answered)
            echoed(server) shouldBe listOf(FIRST, SECOND, FOURTH)
            channel.writes shouldBe listOf(1, 2)
            recorder.events shouldNotContain ORPHANED
            connection.outstanding shouldBe 0
        }

        test("orphans every reply of a pipeline cancelled after its frames were taken and keeps the order") {
            val recorder = Recorder()
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val server = echoing()
            val connection = connectionOf(ScriptedChannel(server, gate = gate), recorder)
            val gone = async { connection.exchange(pipeline(LEFT)) }
            val kept = async { connection.single(echo(SECOND)) }
            testScheduler.runCurrent()
            gone.cancel()
            gate.open(CALLERS)
            kept.await() shouldBe answered(SECOND)
            echoed(server) shouldBe piecesOf(LEFT) + SECOND
            recorder.events.count { event -> event == ORPHANED } shouldBe PIPELINED
            connection.outstanding shouldBe 0
        }

        test("withdraws a post cancelled before its frame was taken") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val server = echoing()
            val connection = connectionOf(ScriptedChannel(server, gate = gate))
            val first = async { connection.single(echo(FIRST)) }
            val posted = async { connection.post(listOf(Frame.of(SUBSCRIBE, TOPIC))) }
            testScheduler.runCurrent()
            posted.cancel()
            gate.open(CALLERS)
            first.await() shouldBe answered(FIRST)
            server.names shouldBe listOf(ECHO)
        }
    }

    context("failing a write").config(coroutineTestScope = true) {
        test("fails exactly the callers of the refused write and every caller after it, and never the answered") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val server = echoing { command -> command.last() == "bad" }
            val connection = connectionOf(ScriptedChannel(server, gate = gate))
            val first = async { connection.single(echo(FIRST)) }
            val refused = echoes(connection, listOf("bad", THIRD))
            val posted = async { connection.post(listOf(Frame.of(SUBSCRIBE, TOPIC))) }
            testScheduler.runCurrent()
            gate.open(1)
            first.await() shouldBe answered(FIRST)
            gate.open(1)
            val failure = ClientFailure.Connection(Phase.Write, REFUSED)
            refused.awaitAll() shouldBe List(REFUSED_CALLERS) { Outcome.Failure(failure) }
            posted.await() shouldBe Outcome.Failure(failure)
            connection.failure shouldBe failure
            connection.single(echo("later")) shouldBe Outcome.Failure(failure)
            connection.outstanding shouldBe 0
        }

        test("breaks the connection instead of locking it when the transport throws while it writes") {
            val connection = connectionOf(ThrowingChannel(ScriptedChannel(echoing())))
            val failure = ClientFailure.Connection(Phase.Write, THROWN)
            connection.single(echo(FIRST)) shouldBe Outcome.Failure(failure)
            connection.failure shouldBe failure
            connection.single(echo(SECOND)) shouldBe Outcome.Failure(failure)
            connection.outstanding shouldBe 0
        }

        test("fails what queued behind a write with the failure of a connection closed meanwhile") {
            val gate = Channel<Unit>(Channel.UNLIMITED)
            val channel = ScriptedChannel(echoing(), gate = gate)
            val connection = connectionOf(channel)
            val calls = echoes(connection, listOf(FIRST, SECOND))
            val posted = async { connection.post(listOf(Frame.of(SUBSCRIBE, TOPIC))) }
            testScheduler.runCurrent()
            connection.close()
            gate.open(CALLERS)
            calls.awaitAll() shouldBe List(REFUSED_CALLERS) { Outcome.Failure(ClientFailure.Closed) }
            posted.await() shouldBe Outcome.Failure(ClientFailure.Closed)
            channel.writes shouldBe listOf(1)
            connection.outstanding shouldBe 0
        }

        test("writes in the caller when the connection was never started") {
            val server = echoing()
            val connection = connectionOf(ScriptedChannel(server), isStarted = false)
            connection.post(listOf(Frame.of(SUBSCRIBE, TOPIC))) shouldBe Outcome.Success(Unit)
            server.names shouldBe listOf(SUBSCRIBE)
        }
    }

    context("coalescing over TLS").config(coroutineTestScope = true) {
        test("answers concurrent callers and a pipeline larger than a record in fewer socket writes than callers") {
            val peers = TlsPeers.of(UnconfinedTestDispatcher(testScheduler))
            val handshaken = async { peers.server.handshake() }
            peers.client.handshake() shouldBe null
            handshaken.await() shouldBe null
            backgroundScope.launch { EchoResponder(peers.server).answer() }
            val connection = connectionOf(peers.client)
            peers.clientSocket.isWriteHeld = true
            val before = peers.clientSocket.writes
            val texts = List(CALLERS) { index -> index.toString() }
            val calls = echoes(connection, texts)
            val large = "l".repeat(LARGE_VALUE)
            val pipeline = async { connection.exchange(List(PIPELINED) { echo(large) }) }
            testScheduler.runCurrent()
            peers.clientSocket.isWriteHeld = false
            calls.awaitAll() shouldBe texts.map(::answered)
            pipeline.await() shouldBe List(PIPELINED) { answered(large) }
            val written = peers.clientSocket.writes - before
            written shouldBe TLS_WRITES
        }
    }

    context("matching replies under random concurrency").config(coroutineTestScope = true) {
        test("answers every caller that stayed its own reply, in the order of the wire, and orphans the rest") {
            checkAll(
                genA = Arb.list(Arb.int(0..MAX_PAYLOAD), 1..MAX_CALLERS),
                genB = Arb.list(Arb.int(0..MAX_CALLERS), 0..MAX_STEPS),
            ) { sizes, steps ->
                val recorder = Recorder()
                val gate = Channel<Unit>(Channel.UNLIMITED)
                val server = echoing()
                val connection = connectionOf(ScriptedChannel(server, gate = gate), recorder)
                val texts = sizes.mapIndexed { index, size -> textOf(index, size) }
                val calls = echoes(connection, texts)
                testScheduler.runCurrent()
                val cancelled = mutableSetOf<Int>()
                steps.forEach { step ->
                    val target = (step - 1).mod(calls.size)
                    val isCancelling = step > 0 && calls[target].isActive
                    if (isCancelling) cancelled += target
                    if (isCancelling) calls[target].cancel()
                    if (step == 0) gate.open(1)
                    testScheduler.runCurrent()
                }
                gate.open(calls.size)
                testScheduler.runCurrent()
                val kept = texts.indices.filterNot(cancelled::contains)
                kept.map { index -> calls[index].await() } shouldBe kept.map { index -> answered(texts[index]) }
                val wire = echoed(server).map(::indexOf)
                wire shouldBe wire.sorted()
                wire.toSet().size shouldBe wire.size
                wire shouldContainAll kept
                recorder.events.count { event -> event == ORPHANED } shouldBe wire.count(cancelled::contains)
                connection.outstanding shouldBe 0
                connection.isOpen shouldBe true
                connection.close()
            }
        }
    }
})
