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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.sentinel

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.fixture.DOWN
import com.davils.kredis.sentinel.fixture.FakeDataPeer
import com.davils.kredis.sentinel.fixture.FakeWorld
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.MASTER
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.Q
import com.davils.kredis.sentinel.fixture.R
import com.davils.kredis.sentinel.fixture.S1
import com.davils.kredis.sentinel.fixture.S2
import com.davils.kredis.sentinel.fixture.S3
import com.davils.kredis.sentinel.fixture.addressOf
import com.davils.kredis.sentinel.fixture.connectorOf
import com.davils.kredis.sentinel.fixture.read
import com.davils.kredis.sentinel.fixture.sentinelOf
import com.davils.kredis.sentinel.fixture.served
import com.davils.kredis.sentinel.fixture.valueOf
import com.davils.kredis.sentinel.fixture.write
import com.davils.kredis.sentinel.internal.Meters
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "key"
private const val PEERS: Int = 20
private const val LOOKUP: Int = 2
private const val TWICE: Double = 2.0
private const val CALLS: Double = 5.0

private val NO_PRIMARY: Outcome<Nothing, ClientFailure> =
    Outcome.Failure(ClientFailure.Unavailable(UnavailableReason.NoPrimary))
private const val EVENTS: Int = 3
private const val RECORDER: String = "test.recorder"

@OptIn(ExperimentalCoroutinesApi::class)
class SentinelTest : FunSpec({
    context("finding the primary").config(coroutineTestScope = true) {
        test("asks the first sentinel and follows the primary it names once ROLE confirms it") {
            val connector = connectorOf(FakeWorld(primary = P))
            val sentinel = sentinelOf(connector)

            sentinel.refresh() shouldBe Outcome.Success(P)
            sentinel.primary.value shouldBe P
            sentinel.execute(write(KEY)) shouldBe served(P)
            sentinel.toString() shouldBe "Sentinel(sentinel, primary=$P, 1 sentinels, open)"
            sentinel.check() shouldBe Health.Up
        }

        test("asks the next sentinel when one is down or does not know the primary") {
            val world = FakeWorld(primary = P)
            world.stop(S1)
            world.forget(S2)
            val sentinel = sentinelOf(connectorOf(world)) {
                sentinel(HOST, S1.port)
                sentinel(HOST, S2.port)
                sentinel(HOST, S3.port)
            }

            sentinel.refresh() shouldBe Outcome.Success(P)
        }

        test("refuses a named primary that is no primary and closes its client") {
            val world = FakeWorld(primary = P)
            world.demote(P)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector)

            sentinel.refresh() shouldBe NO_PRIMARY
            connector.data.all(FakeDataPeer::isClosed) shouldBe true
            sentinel.check() shouldBe Health.down(ReasonCode.CheckFailed)
            sentinel.execute(write(KEY)) shouldBe NO_PRIMARY
        }

        test("fails with the last failure when no sentinel answers") {
            val world = FakeWorld(primary = P)
            world.stop(S1)
            val sentinel = sentinelOf(connectorOf(world))

            sentinel.refresh() shouldBe Outcome.Failure(DOWN)
            sentinel.primary.value shouldBe null
        }

        test("fails when the primary cannot be reached") {
            val world = FakeWorld(primary = P)
            world.stop(P)
            val sentinel = sentinelOf(connectorOf(world))

            sentinel.refresh() shouldBe Outcome.Failure(DOWN)
        }

        test("learns the other sentinels, up to its limit, and asks them when the first fails") {
            val peers = List(PEERS) { index -> addressOf(30_000 + index) }
            val world = FakeWorld(primary = P, peers = listOf(S2) + peers)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector)
            sentinel.refresh()
            world.stop(S1)
            world.failover(Q)

            sentinel.refresh() shouldBe Outcome.Success(Q)
            val shown = sentinel.toString()
            shown shouldBe "Sentinel(sentinel, primary=$Q, ${SentinelBuilder.MAX_SENTINELS} sentinels, open)"
            connector.sentinels.size shouldBe SentinelBuilder.MAX_SENTINELS
        }

        test("follows the primary even when the sentinels cannot list their peers and replicas") {
            val world = FakeWorld(primary = P, replicas = listOf(R))
            world.isListing = false
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                readFrom = ReadFrom.PreferReplica
            }

            sentinel.refresh() shouldBe Outcome.Success(P)
            connector.data.single().replicas shouldBe emptyList()
        }

        test("is unknown and healthy before the first lookup ran") {
            val world = FakeWorld(primary = P)
            world.stop(S1)
            val builder = SentinelBuilder()
            builder.sentinel(HOST, S1.port)
            val sentinel = Sentinel(
                configuration = builder.build(),
                connector = connectorOf(world),
                parent = backgroundScope,
                dispatcher = StandardTestDispatcher(testScheduler),
            )

            sentinel.check() shouldBe Health.Up
            sentinel.toString() shouldBe "Sentinel(sentinel, primary=unknown, 1 sentinels, open)"
            sentinel.drain(1.seconds) shouldBe true
        }

        test("maps the addresses the sentinels announce") {
            val hidden = addressOf(port = 6379, host = "10.0.0.1")
            val world = FakeWorld(primary = P)
            world.announce(sentinel = S1, address = hidden)
            val sentinel = sentinelOf(connectorOf(world)) {
                sentinel(HOST, S1.port)
                addressMap { from("10.0.0.1").to(HOST, P.port) }
            }

            sentinel.refresh() shouldBe Outcome.Success(P)
        }

        test("keeps an address that the address map fails to map") {
            val sentinel = sentinelOf(connectorOf(FakeWorld(primary = P))) {
                sentinel(HOST, S1.port)
                addressMap = AddressMap { address -> error("cannot map $address") }
            }

            sentinel.refresh() shouldBe Outcome.Success(P)
        }

        test("is repeated on its interval and keeps the client while the primary stays") {
            val world = FakeWorld(primary = P)
            val connector = connectorOf(world)
            sentinelOf(connector) {
                sentinel(HOST, S1.port)
                refreshInterval = 1.minutes
            }

            val peer = connector.sentinels.single()
            delay(1.seconds)
            peer.commands.size shouldBe LOOKUP
            delay(1.minutes)

            peer.commands.size shouldBe LOOKUP * 2
            connector.data.size shouldBe 1
        }
    }

    context("a failover").config(coroutineTestScope = true) {
        test("is followed once a sentinel announces it and the previous client retires") {
            val registry = meterRegistry()
            val recorder = EventRecorder<SentinelEvent>()
            val bus = testEventBus(backgroundScope) { topic(SentinelEvent.TOPIC) }
            bus[SentinelEvent.TOPIC].consume(RECORDER) { handle(recorder::record) }
            val world = FakeWorld(primary = P)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                meters = registry
                events = bus
            }
            sentinel.refresh()

            world.failover(Q)
            world.switches.emit("other $P $Q")
            sentinel.primary.value shouldBe P
            world.switches.emit("$MASTER $P $Q")

            sentinel.primary.value shouldBe Q
            connector.data.first().isRetired shouldBe true
            registry.valueOf(Meters.NOTIFICATIONS) shouldBe 1.0
            registry.valueOf(Meters.FAILOVERS) shouldBe TWICE
            recorder.awaitCount(EVENTS).map { envelope -> envelope.payload } shouldBe listOf(
                SentinelEvent.Followed(sentinel = SentinelBuilder.DEFAULT_NAME, primary = P, replicas = 0),
                SentinelEvent.Switched(SentinelBuilder.DEFAULT_NAME),
                SentinelEvent.Followed(sentinel = SentinelBuilder.DEFAULT_NAME, primary = Q, replicas = 0),
            )
        }

        test("is followed on the interval when a sentinel refuses the subscription to its announcements") {
            val recorder = EventRecorder<SentinelEvent>()
            val bus = testEventBus(backgroundScope) { topic(SentinelEvent.TOPIC) }
            bus[SentinelEvent.TOPIC].consume(RECORDER) { handle(recorder::record) }
            val refusal = ClientFailure.Server(code = ErrorCode.NoPermission, diagnostic = null)
            val world = FakeWorld(primary = P)
            world.subscriptionRefusal = refusal
            val sentinel = sentinelOf(connectorOf(world)) {
                sentinel(HOST, S1.port)
                refreshInterval = 1.minutes
                events = bus
            }
            delay(1.seconds)
            sentinel.primary.value shouldBe P

            world.failover(Q)
            delay(1.minutes)

            sentinel.primary.value shouldBe Q
            val payloads = recorder.awaitCount(EVENTS).map { envelope -> envelope.payload }
            payloads.first() shouldBe SentinelEvent.SwitchesRefused(
                sentinel = SentinelBuilder.DEFAULT_NAME,
                address = S1,
                failure = refusal,
            )
        }

        test("sends a write that the old primary refused with READONLY once more to the new one") {
            val world = FakeWorld(primary = P)
            val sentinel = sentinelOf(connectorOf(world))
            sentinel.refresh()

            world.failover(Q)

            sentinel.execute(write(KEY)) shouldBe served(Q)
        }

        test("hands back READONLY when the sentinels still name the same primary") {
            val world = FakeWorld(primary = P)
            val sentinel = sentinelOf(connectorOf(world))
            sentinel.refresh()
            world.demote(P)
            world.stop(S1)

            val failure = sentinel.execute(write(KEY)).failureOrNull() as? ClientFailure.Server

            failure?.code shouldBe ErrorCode.ReadOnly
            sentinel.check() shouldBe Health.degraded(ReasonCode.StateMatched)
        }

        test("hands back READONLY when the primary still confirms its role") {
            val world = FakeWorld(primary = P)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector)
            sentinel.refresh()
            world.refuseWrites(P)

            val failure = sentinel.execute(write(KEY)).failureOrNull() as? ClientFailure.Server

            failure?.code shouldBe ErrorCode.ReadOnly
            connector.data.size shouldBe 1
        }

        test("is degraded at most while the client of the primary is unhealthy and a lookup failed") {
            val world = FakeWorld(primary = P)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector)
            sentinel.refresh()
            val unhealthy = Health.down(ReasonCode.CheckFailed)
            connector.data.single().health = unhealthy
            world.stop(S1)
            sentinel.refresh()

            sentinel.check() shouldBe unhealthy
        }

        test("is looked for after a connection broke") {
            val registry = meterRegistry()
            val world = FakeWorld(primary = P)
            val sentinel = sentinelOf(connectorOf(world)) {
                sentinel(HOST, S1.port)
                meters = registry
            }
            sentinel.refresh()
            world.stop(P)

            sentinel.execute(write(KEY)) shouldBe Outcome.Failure(DOWN)
            sentinel.pipeline { } shouldBe Outcome.Failure(DOWN)
            sentinel.transaction { } shouldBe Outcome.Failure(DOWN)
            sentinel.exclusive { } shouldBe Outcome.Failure(DOWN)
            sentinel.block(BlockingCommand(read("k"), null)) shouldBe Outcome.Failure(DOWN)

            registry.valueOf(Meters.RESOLUTIONS, "failed") shouldBe CALLS
        }
    }

    context("the primary").config(coroutineTestScope = true) {
        test("runs pipelines, transactions and exclusive scopes on its own client") {
            val sentinel = sentinelOf(connectorOf(FakeWorld(primary = P)))

            sentinel.pipeline { } shouldBe Outcome.Failure(FakeDataPeer.NOT_RUN)
            sentinel.transaction { } shouldBe Outcome.Failure(FakeDataPeer.NOT_RUN)
            sentinel.exclusive { } shouldBe Outcome.Failure(FakeDataPeer.NOT_RUN)
            sentinel.block(BlockingCommand(read("k"), null)) shouldBe Outcome.Failure(FakeDataPeer.NOT_RUN)
        }

        test("hands out its client and its health") {
            val connector = connectorOf(FakeWorld(primary = P))
            val sentinel = sentinelOf(connector)

            sentinel.client().getOrNull() shouldBe connector.data.single().client
            sentinel.drain(1.seconds) shouldBe true
            connector.data.single().health = Health.degraded(ReasonCode.StateMatched)
            sentinel.check() shouldBe Health.degraded(ReasonCode.StateMatched)
        }
    }

    context("reads").config(coroutineTestScope = true) {
        test("run on the replicas the sentinels report") {
            val connector = connectorOf(FakeWorld(primary = P, replicas = listOf(R)))
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                readFrom = ReadFrom.PreferReplica
            }

            sentinel.execute(read(KEY)) shouldBe served(P)

            connector.data.single().replicas shouldBe listOf(R)
        }

        test("fail without a replica when only replicas may serve") {
            val connector = connectorOf(FakeWorld(primary = P))
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                readFrom = ReadFrom.Replica
            }

            sentinel.execute(read(KEY)) shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NoReplica))
            sentinel.execute(write(KEY)) shouldBe served(P)
        }

        test("stay on the primary when they should") {
            val connector = connectorOf(FakeWorld(primary = P, replicas = listOf(R)))
            val sentinel = sentinelOf(connector)

            sentinel.execute(read(KEY)) shouldBe served(P)
            connector.data.single().replicas shouldBe emptyList()
        }
    }

    context("a closed client").config(coroutineTestScope = true) {
        test("closes cleanly before it ever found a primary") {
            val world = FakeWorld(primary = P)
            world.stop(S1)
            val connector = connectorOf(world)
            val sentinel = sentinelOf(connector)

            sentinel.close()

            connector.data shouldBe emptyList()
            sentinel.isClosed shouldBe true
        }

        test("refuses every call, closes its clients and tells about it") {
            val recorder = EventRecorder<SentinelEvent>()
            val bus = testEventBus(backgroundScope) { topic(SentinelEvent.TOPIC) }
            bus[SentinelEvent.TOPIC].consume(RECORDER) { handle(recorder::record) }
            val connector = connectorOf(FakeWorld(primary = P))
            val sentinel = sentinelOf(connector) {
                sentinel(HOST, S1.port)
                events = bus
            }
            sentinel.refresh()

            sentinel.close()
            sentinel.close()

            val closed = Outcome.Failure(ClientFailure.Closed)
            sentinel.isClosed shouldBe true
            sentinel.refresh() shouldBe closed
            sentinel.execute(write(KEY)) shouldBe closed
            sentinel.pipeline { } shouldBe closed
            sentinel.transaction { } shouldBe closed
            sentinel.exclusive { } shouldBe closed
            sentinel.block(BlockingCommand(read("k"), null)) shouldBe closed
            sentinel.client() shouldBe closed
            sentinel.check() shouldBe Health.down(ReasonCode.Reported)
            sentinel.toString() shouldBe "Sentinel(sentinel, primary=$P, 1 sentinels, closed)"
            connector.sentinels.all { peer -> peer.isClosed } shouldBe true
            connector.data.all(FakeDataPeer::isClosed) shouldBe true
            recorder.awaitCount(2).last().payload shouldBe SentinelEvent.Closed(SentinelBuilder.DEFAULT_NAME)
        }
    }
})
