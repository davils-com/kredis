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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kontinuity.bulkhead.bulkheadConfig
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.ratelimiter.rateLimiterConfig
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.connection.DedicatedConnection
import com.davils.kredis.core.connection.HeartbeatBuilder
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.failure.RejectionKind
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.fixture.ScriptedChannel
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.Store
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.elements
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.failure
import com.davils.kredis.core.fixture.get
import com.davils.kredis.core.fixture.incr
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.fixture.push
import com.davils.kredis.core.fixture.set
import com.davils.kredis.core.fixture.value
import com.davils.kredis.core.pool.HealthCheck
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.tracking.Invalidation
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import kotlinx.io.bytestring.ByteString
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val CONNECTIONS: Int = 3
private const val XREAD: String = "XREAD"
private const val CLIENT: String = "CLIENT"
private const val ATTEMPTS: Int = 3
private const val BREAKER_CALLS: Int = 200
private const val WRONG_TYPE: String = "WRONGTYPE Operation against a key"
private const val REPLICA: String = "replica-1"
private const val SELECT: String = "SELECT"
private const val BLPOP: String = "BLPOP"
private const val EXEC: String = "EXEC"
private const val UNWATCH: String = "UNWATCH"
private const val SUBSCRIBE: String = "SUBSCRIBE"
private const val DEDICATED: Int = 3
private const val MANY_PUSHES: Int = 2_000
private const val LARGE_PUSH: Int = 64 * 1_024

private fun storeServer(): ScriptedServer {
    val store = Store()
    return ScriptedServer(responder = store::answer)
}

private fun failedTransport(count: Int, phase: Phase = Phase.Connect): ScriptedTransport =
    ScriptedTransport(storeServer(), failures = List(count) { ClientFailure.Connection(phase) })

@OptIn(ExperimentalCoroutinesApi::class, DavilsInternal::class, ExperimentalAtomicApi::class)
class ClientTest : FunSpec({
    context("commands").config(coroutineTestScope = true) {
        test("are executed and decoded") {
            val client = clientOf(ScriptedTransport(storeServer()))
            client.state.value shouldBe ClientState.Created
            client.execute(set(key = "a", value = "1")) shouldBe Outcome.Success(Unit)
            client.execute(get("a")) shouldBe Outcome.Success("1")
            client.execute(get("missing")) shouldBe Outcome.Success(null)
            client.state.value shouldBe ClientState.Ready
        }

        test("report errors of the server without their text unless the diagnostics are on") {
            val server = ScriptedServer { command ->
                listOf(error(WRONG_TYPE)).takeIf { command.first() == "INCR" }
            }
            val silentClient = clientOf(ScriptedTransport(server))
            val silent = silentClient.execute(incr("a")).failure()
            silent shouldBe ClientFailure.Server(
                code = ErrorCode.WrongType,
                diagnostic = null,
                detail = WRONG_TYPE,
            )
            val verbose = clientOf(ScriptedTransport(server), isTimed = false) {
                telemetry {
                    isDiagnosticsEnabled = true
                    timeSource = testScheduler.timeSource
                }
            }
            val diagnosed = verbose.execute(incr("a")).failsWith<ClientFailure.Server>()
            diagnosed.diagnostic shouldBe WRONG_TYPE
        }

        test("report replies their decoder cannot read, and decoders that throw") {
            val server = ScriptedServer { command -> listOf(Reply.Status("nope")).takeIf { command.first() == "INCR" } }
            val client = clientOf(ScriptedTransport(server))
            client.execute(incr("a")).failsWith<ClientFailure.Decode>().command shouldBe "INCR"
            val throwing = command<Unit>("PING", { throw IllegalStateException("decoder bug") }, Safety.ReadOnly)
            client.execute(throwing).failsWith<ClientFailure.Decode>()
        }

        test("refuse commands that block or change the state of the shared connection") {
            val server = storeServer()
            val client = clientOf(ScriptedTransport(server))
            client.execute(command(SELECT, Decoders.ok) { number(1L) }).failure() shouldBe
                ClientFailure.Unsupported(UnsupportedReason.StatefulCommand)
            client.execute(command(BLPOP, Decoders.reply) { key(Key.of("q")) }).failure() shouldBe
                ClientFailure.Unsupported(UnsupportedReason.BlockingCommand)
            client.execute(command(XREAD, Decoders.reply) { token("block") }).failure() shouldBe
                ClientFailure.Unsupported(UnsupportedReason.BlockingCommand)
            client.execute(
                command(XREAD, Decoders.reply) { token("COUNT") },
            ) shouldBe Outcome.Success(Reply.Status("OK"))
            server.names shouldNotContain SELECT
        }

        test("let read-only subcommands of CLIENT and XREAD with a key named block through") {
            val server = storeServer()
            val client = clientOf(ScriptedTransport(server))
            val list = command(name = CLIENT, decoder = Decoders.reply, safety = Safety.ReadOnly, subcommand = "LIST")
            client.execute(list) shouldBe Outcome.Success(Reply.Status("OK"))
            val rename = command(CLIENT, Decoders.ok, subcommand = "SETNAME") { token("x") }
            client.execute(rename).failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.StatefulCommand)
            val bare = command(CLIENT, Decoders.ok) { token("SETNAME") }
            client.execute(bare).failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.StatefulCommand)
            val read = command(XREAD, Decoders.reply) {
                token("STREAMS")
                token("block")
                token("0")
            }
            client.execute(read) shouldBe Outcome.Success(Reply.Status("OK"))
        }

        test("time out a command whose reply does not come") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "GET" } }
            val client = clientOf(ScriptedTransport(server)) { resilience { attempts = 1 } }
            client.execute(get("a")).failure() shouldBe ClientFailure.Timeout(5.seconds, Phase.Reply)
        }

        test("time out opening a connection whose handshake is not answered") {
            val client = clientOf(ScriptedTransport(ScriptedServer(), isAnswering = false)) {
                resilience { attempts = 1 }
                connection { connectTimeout = 1.seconds }
            }
            client.execute(get("a")).failure() shouldBe ClientFailure.Timeout(1.seconds, Phase.Handshake)
        }
    }

    context("connecting").config(coroutineTestScope = true) {
        test("opens every multiplexed connection up front") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) { connection { multiplexing = CONNECTIONS } }
            client.connect().shouldBeInstanceOf<Outcome.Success<ServerInfo>>()
            transport.channels.size shouldBe CONNECTIONS
        }

        test("tries a server it cannot reach as often as the resilience allows") {
            val transport = failedTransport(count = ATTEMPTS)
            val client = clientOf(transport) { resilience { backoff = fixed(1.milliseconds) } }
            client.connect().failure() shouldBe ClientFailure.Connection(Phase.Connect)
            transport.requests.size shouldBe ATTEMPTS
        }

        test("reconnects after the connection broke") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport)
            client.execute(get("a"))
            transport.channels.single().hangUp()
            yield()
            client.execute(get("a")) shouldBe Outcome.Success(null)
            transport.channels.size shouldBe 2
        }
    }

    context("resilience").config(coroutineTestScope = true) {
        test("tries a read again after a failure whose result is unknown") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) { resilience { backoff = fixed(1.milliseconds) } }
            client.connect()
            transport.channels.single().hangUp()
            yield()
            client.execute(get("a")) shouldBe Outcome.Success(null)
        }

        test("never tries an unsafe command again after it was written") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "INCR" } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) { resilience { backoff = fixed(1.milliseconds) } }
            client.connect()
            val pending = async { client.execute(incr("a")) }
            yield()
            transport.channels.single().hangUp()
            val broken = pending.await().failsWith<ClientFailure.Connection>()
            broken.phase shouldBe Phase.Reply
            server.names.count { name -> name == "INCR" } shouldBe 1
        }

        test("tries an unsafe command again when the server refused it before running it") {
            val refused = AtomicBoolean(false)
            val server = ScriptedServer { command ->
                val isIncrement = command.first() == "INCR"
                val isFirst = isIncrement && !refused.exchange(true)
                listOf(
                    error("LOADING Redis is loading"),
                ).takeIf { isFirst } ?: listOf(integer(1)).takeIf { isIncrement }
            }
            val client = clientOf(ScriptedTransport(server)) { resilience { backoff = fixed(1.milliseconds) } }
            client.execute(incr("a")) shouldBe Outcome.Success(1L)
            server.names.count { name -> name == "INCR" } shouldBe 2
        }

        test("opens a circuit breaker after server faults and rejects calls while it is open") {
            val client = clientOf(failedTransport(count = 100)) {
                resilience {
                    attempts = 1
                    circuitBreaker = circuitBreakerConfig {}
                }
            }
            repeat(BREAKER_CALLS) { client.execute(get("a")) }
            client.execute(get("a")).failure() shouldBe ClientFailure.Rejected(RejectionKind.CircuitOpen)
            client.check().status shouldBe HealthStatus.Down
        }

        test("rejects calls past the rate it may send at") {
            val client = clientOf(ScriptedTransport(storeServer())) {
                resilience {
                    attempts = 1
                    rateLimiter = rateLimiterConfig {
                        limitForPeriod = 1
                        limitRefreshPeriod = 1.minutes
                        timeout = Duration.ZERO
                    }
                }
            }
            client.execute(get("a")) shouldBe Outcome.Success(null)
            client.execute(get("a")).failure() shouldBe ClientFailure.Rejected(RejectionKind.RateLimited)
        }

        test("opens a circuit breaker of its own for connecting") {
            val client = clientOf(failedTransport(count = BREAKER_CALLS)) {
                resilience {
                    attempts = 1
                    connectCircuitBreaker = circuitBreakerConfig {}
                }
            }
            repeat(BREAKER_CALLS) { client.connect() }
            client.connect().failure() shouldBe ClientFailure.Rejected(RejectionKind.CircuitOpen)
            client.check().status shouldBe HealthStatus.Down
        }

        test("rejects calls the bulkhead has no room for") {
            val client = clientOf(ScriptedTransport(ScriptedServer { emptyList() }, isAnswering = false)) {
                resilience {
                    attempts = 1
                    bulkhead = bulkheadConfig {
                        maxConcurrentCalls = 1
                        maxWaitingCalls = 0
                    }
                }
            }
            val first = async { client.execute(get("a")) }
            yield()
            client.execute(get("b")).failure() shouldBe ClientFailure.Rejected(RejectionKind.Saturated)
            first.cancel()
        }
    }

    context("pipelines").config(coroutineTestScope = true) {
        test("send their commands together and settle every result") {
            val client = clientOf(ScriptedTransport(storeServer()))
            val outcome = client.pipeline {
                Triple(queue(set(key = "a", value = "1")), queue(get("a")), queue(incr("n")))
            }
            val queued = outcome.shouldBeInstanceOf<Outcome.Success<Triple<*, *, *>>>().value
            (queued.first as? Queued<*>)?.result shouldBe Outcome.Success(Unit)
            (queued.second as? Queued<*>)?.result shouldBe Outcome.Success("1")
            (queued.third as? Queued<*>)?.result shouldBe Outcome.Success(1L)
        }

        test("report a result that was read before the pipeline ran") {
            val client = clientOf(ScriptedTransport(storeServer()))
            client.pipeline {
                val entry = queue(get("a"))
                entry.result shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NotExecuted))
            }
        }

        test("are empty without a write and refuse commands that do not belong into them") {
            val server = storeServer()
            val client = clientOf(ScriptedTransport(server))
            client.pipeline { 1 } shouldBe Outcome.Success(1)
            server.commands shouldBe emptyList()
            val refused = client.pipeline { queue(command("MULTI", Decoders.ok)) }
            refused.failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.StatefulCommand)
        }

        test("refuse more commands or a command with more arguments than the limits allow, before writing") {
            val server = storeServer()
            val client = clientOf(ScriptedTransport(server))
            val tooLarge = ClientFailure.Unsupported(UnsupportedReason.TooLarge)
            val long = client.pipeline { repeat(Limits.MAX_PIPELINE_COMMANDS + 1) { queue(get("a")) } }
            long.failure() shouldBe tooLarge
            val wide = command("MSET", Decoders.ok) { repeat(Limits.MAX_ARGUMENTS + 1) { number(0L) } }
            client.execute(wide).failure() shouldBe tooLarge
            client.pipeline { queue(wide) }.failure() shouldBe tooLarge
            server.commands shouldBe emptyList()
        }

        test("fail every queued command when the connection breaks") {
            val transport = ScriptedTransport(
                ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "INCR" } },
            )
            val client = clientOf(transport) { resilience { attempts = 1 } }
            client.connect()
            val pending = async { client.pipeline { queue(incr("a")) } }
            yield()
            transport.channels.single().hangUp()
            pending.await().failsWith<ClientFailure.Connection>()
        }
    }

    context("transactions").config(coroutineTestScope = true) {
        test("commit their queued commands between MULTI and EXEC") {
            val queuedReply = listOf(Reply.Status("QUEUED"))
            val replies = mapOf(
                "EXEC" to listOf(elements(Reply.Status("OK"), integer(2))),
                "SET" to queuedReply,
                "INCR" to queuedReply,
            )
            val server = ScriptedServer { command -> replies[command.first()] }
            val client = clientOf(ScriptedTransport(server))
            val outcome = client.transaction {
                watch(listOf(Key.of("a"))) shouldBe Outcome.Success(Unit)
                commit {
                    val written = queue(set(key = "a", value = "1"))
                    val counted = queue(incr("n"))
                    written to counted
                }
            }
            val committed = outcome.value().shouldBeInstanceOf<TransactionResult.Committed<*>>()
            committed.value shouldBe committed.value
            server.names shouldBe listOf("HELLO", "CLIENT", "WATCH", "MULTI", "SET", "INCR", "EXEC")
        }

        test("abort when a watched key changed") {
            val server = ScriptedServer { command -> listOf(Reply.Nil).takeIf { command.first() == "EXEC" } }
            val client = clientOf(ScriptedTransport(server))
            val result = client.transaction {
                watch(listOf(Key.of("a")))
                commit { queue(incr("a")) }
            }
            result shouldBe Outcome.Success(TransactionResult.Aborted)
        }

        test("report an EXEC the server refused") {
            val server = ScriptedServer { command ->
                listOf(error("EXECABORT Transaction discarded")).takeIf { command.first() == "EXEC" }
            }
            val client = clientOf(ScriptedTransport(server))
            val result = client.transaction { commit { queue(incr("a")) } }
            val failed = result.value().shouldBeInstanceOf<TransactionResult.Failed>()
            failed.failure.shouldBeInstanceOf<ClientFailure.Server>().code shouldBe ErrorCode.ExecAbort
        }

        test("commit only once and unwatch what was not committed") {
            val server = storeServer()
            val client = clientOf(ScriptedTransport(server))
            client.transaction {
                watch(listOf(Key.of("a")))
                execute(get("a")) shouldBe Outcome.Success(null)
                execute(command(SELECT, Decoders.ok)).failure() shouldBe
                    ClientFailure.Unsupported(UnsupportedReason.StatefulCommand)
            }
            server.names shouldContain "UNWATCH"
            client.transaction {
                commit { 1 }
                commit { 2 }.shouldBeInstanceOf<TransactionResult.Failed>()
                execute(get("a")).failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.ScopeEnded)
                watch(emptyList()).failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.ScopeEnded)
            }
        }
    }

    context("transactions that go wrong").config(coroutineTestScope = true) {
        test("fail every queued command and give up their connection when EXEC is not answered") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == EXEC } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) { pool { healthCheck = HealthCheck.Never } }
            val queued = mutableListOf<Queued<Long>>()
            val result = client.transaction { commit { queued += queue(incr("a")) } }
            val timeout = ClientFailure.Timeout(5.seconds, Phase.Reply)
            result shouldBe Outcome.Success(TransactionResult.Failed(timeout))
            queued.single().result shouldBe Outcome.Failure(timeout)
            queued.single().toString() shouldBe "Queued(INCR)"
            client.transaction { 1 }
            transport.channels.size shouldBe 2
        }

        test("refuse an EXEC whose answer holds not one reply per queued command") {
            listOf(integer(1), elements(Reply.Status("OK"))).forEach { answer ->
                val server = ScriptedServer { command -> listOf(answer).takeIf { command.first() == EXEC } }
                val client = clientOf(ScriptedTransport(server))
                val result = client.transaction {
                    commit {
                        queue(incr("a"))
                        queue(incr("b"))
                    }
                }
                result shouldBe Outcome.Success(TransactionResult.Failed(ClientFailure.Decode(EXEC)))
            }
        }

        test("give up a connection whose watch could not be lifted") {
            val refusing = ScriptedServer { command -> listOf(error("ERR no")).takeIf { command.first() == UNWATCH } }
            val silent = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == UNWATCH } }
            listOf(refusing, silent).forEach { server ->
                val transport = ScriptedTransport(server)
                val client = clientOf(transport) { pool { healthCheck = HealthCheck.Never } }
                client.transaction { watch(listOf(Key.of("a"))) }
                client.transaction { 1 }
                transport.channels.size shouldBe 2
                server.names shouldContain UNWATCH
            }
        }
    }

    context("exclusive scopes").config(coroutineTestScope = true) {
        test("run blocking commands on a connection of their own") {
            val server = ScriptedServer { command ->
                listOf(elements(bulk("q"), bulk("job"))).takeIf { command.first() == BLPOP }
            }
            val client = clientOf(ScriptedTransport(server))
            val popped = client.exclusive {
                block(BlockingCommand(command(BLPOP, Decoders.list(Decoders.text)) { key(Key.of("q")) }, 1.seconds))
            }
            popped shouldBe Outcome.Success(Outcome.Success(listOf("q", "job")))
        }

        test("run a blocking command on its own through the client, never again after it failed") {
            val server = ScriptedServer { command ->
                listOf(elements(bulk("q"), bulk("job"))).takeIf { command.first() == BLPOP }
            }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) { pool { healthCheck = HealthCheck.Never } }
            val pop = BlockingCommand(command(BLPOP, Decoders.list(Decoders.text)) { key(Key.of("q")) }, 1.seconds)
            client.block(pop) shouldBe Outcome.Success(listOf("q", "job"))
            client.block(pop) shouldBe Outcome.Success(listOf("q", "job"))
            transport.channels.size shouldBe 1
            server.isWriteFailing = true
            client.block(pop).failsWith<ClientFailure.Connection>()
            server.isWriteFailing = false
            server.names.count { name -> name == BLPOP } shouldBe 2
        }

        test("give their connection back unless a command changed its state") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) { pool { healthCheck = HealthCheck.Never } }
            client.exclusive { execute(get("a")) }
            client.exclusive { execute(get("a")) }
            transport.channels.size shouldBe 1
            client.exclusive { execute(command(SELECT, Decoders.ok) { number(1L) }) }
            client.exclusive { execute(get("a")) }
            transport.channels.size shouldBe 2
        }

        test("refuse calls after their block ended") {
            val client = clientOf(ScriptedTransport(storeServer()))
            val scope = client.exclusive { this }.value()
            val ended = checkNotNull(scope).execute(get("a"))
            ended.failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.ScopeEnded)
        }
    }

    context("dedicated connections").config(coroutineTestScope = true) {
        test("carry push messages to their owner") {
            val server = ScriptedServer { command ->
                listOf(push(bulk("subscribe"), bulk("c"), integer(1))).takeIf { command.first() == SUBSCRIBE }
            }
            val client = clientOf(ScriptedTransport(server))
            val dedicated = client.dedicated().shouldBeInstanceOf<Outcome.Success<DedicatedConnection>>().value
            dedicated.protocol shouldBe Protocol.Resp3
            dedicated.toString() shouldBe "DedicatedConnection(1, isOpen=true)"
            dedicated.post(command(SUBSCRIBE, Decoders.unit) { token("c") }) shouldBe Outcome.Success(Unit)
            dedicated.pushes.first() shouldBe push(bulk("subscribe"), bulk("c"), integer(1))
            dedicated.execute(get("a")) shouldBe Outcome.Success("OK")
            dedicated.close()
            dedicated.isOpen shouldBe false
            dedicated.failure shouldBe ClientFailure.Closed
        }

        test("are forgotten once they closed or broke") {
            val transport = ScriptedTransport(ScriptedServer())
            val client = clientOf(transport)
            val closed = List(DEDICATED) { client.dedicated().value() }
            client.dedicatedCount shouldBe DEDICATED
            closed.forEach { connection -> connection?.close() }
            client.dedicatedCount shouldBe 0
            client.dedicated().value()
            transport.channels.last().hangUp()
            testScheduler.runCurrent()
            client.dedicatedCount shouldBe 0
        }

        test("stay open when the server refuses a posted subscription") {
            val refusal = error("NOPERM this user has no permissions to access one of the channels")
            val server = ScriptedServer { command -> listOf(refusal).takeIf { command.first() == SUBSCRIBE } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport)
            val opened = client.dedicated(isSubscriber = true)
            val dedicated = opened.shouldBeInstanceOf<Outcome.Success<DedicatedConnection>>().value
            dedicated.post(command(SUBSCRIBE, Decoders.unit) { key(Key.of("x")) }) shouldBe Outcome.Success(Unit)
            dedicated.pushes.first() shouldBe push(refusal, bulk(SUBSCRIBE), bulk("x"))
            dedicated.isOpen shouldBe true
            transport.channels.size shouldBe 1
        }
    }

    context("handshakes that never finish").config(coroutineTestScope = true) {
        test("close every connection they opened when the command timeout cancels them") {
            val transport = ScriptedTransport(ScriptedServer(), isAnswering = false)
            val client = clientOf(transport) {
                resilience { attempts = 1 }
                connection {
                    commandTimeout = 1.seconds
                    connectTimeout = 10.seconds
                }
            }
            client.execute(get("a")).failsWith<ClientFailure.Timeout>()
            client.execute(get("a")).failsWith<ClientFailure.Timeout>()
            val opened = transport.channels
            opened.size shouldBe 2
            opened.all(ScriptedChannel::isClosed) shouldBe true
        }

        test("close the connection when the caller is cancelled") {
            val transport = ScriptedTransport(ScriptedServer(), isAnswering = false)
            val client = clientOf(transport)
            val call = async { client.connect() }
            yield()
            call.cancel()
            call.join()
            transport.channels.single().isClosed shouldBe true
        }
    }

    context("the heartbeat of the pool").config(coroutineTestScope = true) {
        test("never lends a connection while it pings it") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "PING" } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) {
                resilience { attempts = 1 }
                pool { healthCheck = HealthCheck.Never }
            }
            client.exclusive { execute(get("a")) } shouldBe Outcome.Success(Outcome.Success("OK"))
            testScheduler.advanceTimeBy(HeartbeatBuilder.DEFAULT_INTERVAL + 1.seconds)
            testScheduler.runCurrent()
            server.names shouldContain "PING"
            client.exclusive { execute(get("b")) } shouldBe Outcome.Success(Outcome.Success("OK"))
            transport.channels.size shouldBe 2
        }
    }

    context("closing while connections are lent").config(coroutineTestScope = true) {
        test("fails a blocking command that waits without a timeout") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == BLPOP } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport)
            val pop = BlockingCommand(command(BLPOP, Decoders.list(Decoders.text)) { key(Key.of("q")) }, null)
            val call = async { client.block(pop) }
            testScheduler.runCurrent()
            server.names shouldContain BLPOP
            client.close()
            call.await() shouldBe Outcome.Failure(ClientFailure.Closed)
            transport.channels.single().isClosed shouldBe true
        }
    }

    context("push messages nobody listens to").config(coroutineTestScope = true) {
        test("break a pooled connection at once instead of piling up") {
            val large = Reply.Bulk(ByteString(ByteArray(LARGE_PUSH)))
            val flood = List(MANY_PUSHES) { push(bulk("message"), large) } + bulk("x")
            val server = ScriptedServer { command -> flood.takeIf { command.first() == "GET" } }
            val transport = ScriptedTransport(server)
            val client = clientOf(transport) { resilience { attempts = 1 } }
            val leased = client.exclusive { execute(get("a")) }
            val result = leased.value()
            result?.failure().shouldBeInstanceOf<ClientFailure.Protocol>()
            transport.channels.single().isClosed shouldBe true
        }
    }

    context("replicas").config(coroutineTestScope = true) {
        test("serve the reads that may run on them") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) {
                replicas {
                    replica(REPLICA)
                    readFrom = ReadFrom.PreferReplica
                }
            }
            client.execute(set(key = "a", value = "1"))
            client.execute(get("a"))
            transport.requests.map { request -> request.address.toString() } shouldBe
                listOf("localhost:6379", "$REPLICA:6379")
        }

        test("fall back to the primary or fail when no replica serves") {
            val failures = List(1) { ClientFailure.Connection(Phase.Connect) }
            val preferred = clientOf(ScriptedTransport(storeServer(), failures = failures)) {
                resilience {
                    attempts = 1
                    backoff = fixed(1.milliseconds)
                }
                replicas {
                    replica(REPLICA)
                    readFrom = ReadFrom.PreferReplica
                }
            }
            preferred.execute(get("a")) shouldBe Outcome.Success(null)
            preferred.check().status shouldBe HealthStatus.Degraded
            val strict = clientOf(ScriptedTransport(storeServer(), failures = failures)) {
                resilience { attempts = 1 }
                replicas {
                    replica(REPLICA)
                    readFrom = ReadFrom.Replica
                }
            }
            strict.execute(get("a")).failure() shouldBe ClientFailure.Unsupported(UnsupportedReason.NoReplica)
        }
    }

    context("client tracking").config(coroutineTestScope = true) {
        test("turns the invalidations of the server into a flow") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) { tracking { isEnabled = true } }
            client.connect()
            val next = backgroundScope.async { client.invalidations.first() }
            yield()
            transport.channels.single().send(push(bulk("invalidate"), elements(bulk("user:1"))))
            next.await() shouldBe Invalidation.Changed(listOf(Key.of("user:1")))
            val flushed = backgroundScope.async { client.invalidations.first() }
            yield()
            transport.channels.single().send(push(bulk("invalidate"), Reply.Nil))
            flushed.await() shouldBe Invalidation.Everything
        }

        test("invalidates everything when a tracked connection breaks") {
            val transport = ScriptedTransport(storeServer())
            val client = clientOf(transport) { tracking { isEnabled = true } }
            client.connect()
            val next = backgroundScope.async { client.invalidations.first() }
            yield()
            transport.channels.single().hangUp()
            next.await() shouldBe Invalidation.Everything
        }
    }

    context("the lifecycle").config(coroutineTestScope = true) {
        test("drains running calls and refuses calls after close") {
            val client = clientOf(ScriptedTransport(storeServer()))
            client.drain(1.seconds) shouldBe true
            client.check().status shouldBe HealthStatus.Up
            client.close()
            client.close()
            client.state.value shouldBe ClientState.Closed
            client.execute(get("a")).failure() shouldBe ClientFailure.Closed
            client.connect().failure() shouldBe ClientFailure.Closed
            client.check().status shouldBe HealthStatus.Down
            client.toString() shouldBe "Client(redis, localhost:6379/0, Closed)"
        }

        test("is down while the primary cannot be reached") {
            val client = clientOf(failedTransport(count = 3)) {
                resilience {
                    attempts = 1
                }
            }
            client.connect()
            client.check().status shouldBe HealthStatus.Down
        }

        test("keeps waiting calls when draining runs out") {
            val server = ScriptedServer { command -> emptyList<Reply>().takeIf { command.first() == "GET" } }
            val client = clientOf(ScriptedTransport(server)) { resilience { attempts = 1 } }
            val pending = async { client.execute(get("a")) }
            yield()
            client.drain(1.milliseconds) shouldBe false
            pending.cancel()
            testScheduler.advanceUntilIdle()
        }
    }
})
