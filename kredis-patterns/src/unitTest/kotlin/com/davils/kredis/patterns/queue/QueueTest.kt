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

import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.commands.stream.StreamId
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.fixture.LOADING
import com.davils.kredis.patterns.fixture.LOADING_FAILURE
import com.davils.kredis.patterns.fixture.Recording
import com.davils.kredis.patterns.fixture.argv
import com.davils.kredis.patterns.fixture.bulk
import com.davils.kredis.patterns.fixture.checkEquality
import com.davils.kredis.patterns.fixture.since
import com.davils.kredis.patterns.internal.QueueScripts
import com.davils.kredis.patterns.queue.fixture.DEAD
import com.davils.kredis.patterns.queue.fixture.GROUP
import com.davils.kredis.patterns.queue.fixture.PAYLOAD
import com.davils.kredis.patterns.queue.fixture.QueueServer
import com.davils.kredis.patterns.queue.fixture.STREAM
import com.davils.kredis.patterns.queue.fixture.delivered
import com.davils.kredis.patterns.queue.fixture.entry
import com.davils.kredis.patterns.queue.fixture.payload
import com.davils.kredis.patterns.queue.fixture.pending
import com.davils.kredis.patterns.queue.fixture.read
import com.davils.kredis.patterns.queue.fixture.taken
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val BUSY_GROUP: String = "BUSYGROUP Consumer Group name already exists"
private const val FIRST: String = "1-0"
private const val SECOND: String = "2-0"
private const val THIRD: String = "3-0"
private const val FOURTH: String = "4-0"
private const val FIFTH: String = "5-0"
private const val EXPIRED: Long = 3
private const val OFFERED: Long = 4
private const val JOB: String = "job"
private const val FIRST_VALUE: String = "first"
private const val SECOND_VALUE: String = "second"
private const val INTERRUPTIONS: Long = 3
private const val XADD: String = "XADD"
private const val XGROUP: String = "XGROUP"
private const val UNREADABLE: String = "unreadable"
private const val MAX_LENGTH: Long = 100
private const val LONGEST_PAYLOAD: Int = 4
private const val DECODED: Long = 7
private val PAUSE = 1.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class QueueTest : FunSpec({
    context("enqueue").config(coroutineTestScope = true) {
        test("adds the payload to the stream") {
            val server = QueueServer().installed()
            server.scripted.on(XADD) { bulk(FIRST) }

            server.texts().enqueue(JOB) shouldBe Outcome.Success(StreamId(FIRST))
            server.scripted.words(XADD) shouldBe listOf(XADD, STREAM, "*", PAYLOAD, JOB)
        }

        test("trims the stream to about its longest length") {
            val server = QueueServer().installed()
            server.scripted.on(XADD) { bulk(FIRST) }

            server.texts { maxLength = MAX_LENGTH }.enqueue(JOB)

            server.scripted.words(XADD) shouldBe listOf(XADD, STREAM, "MAXLEN", "~", "100", "*", PAYLOAD, JOB)
        }

        test("hands on a failure and a missing id") {
            val server = QueueServer().installed()
            server.scripted.on(XADD) { LOADING }
            val failed = server.texts().enqueue(JOB)
            server.scripted.on(XADD) { Reply.Nil }
            val missing = server.texts().enqueue(JOB)

            failed shouldBe Outcome.Failure(LOADING_FAILURE)
            missing shouldBe Outcome.Failure(ClientFailure.Decode(XADD))
        }
    }

    context("acknowledge and reject").config(coroutineTestScope = true) {
        test("settle a delivery on the server") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            val queue = server.texts {
                events = recording.bus
                meters = recording.meters
            }
            val delivery = delivered(FIRST to JOB, attempt = 2)

            queue.acknowledge(delivery) shouldBe Outcome.Success(true)
            queue.reject(delivery) shouldBe Outcome.Success(true)

            server.scripted.argv(QueueScripts.acknowledge) shouldBe listOf(GROUP, FIRST)
            val buried = server.scripted.calls(QueueScripts.bury).single()
            buried.keys shouldBe listOf(STREAM, DEAD)
            server.scripted.argv(QueueScripts.bury) shouldBe listOf(GROUP, FIRST, "2", "rejected")
            recording.events(count = 1) shouldBe listOf(PatternEvent.DeadLettered("jobs", DeadLetterReason.Rejected))
            recording.counted("queue:dead-lettered") shouldBe 1
        }

        test("report nothing for an entry that was no longer pending") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            server.buried = Reply.Integer(0)
            val queue = server.texts { meters = recording.meters }

            queue.reject(delivered(FIRST to JOB)) shouldBe Outcome.Success(false)
            recording.counted("queue:dead-lettered") shouldBe 0
        }
    }

    context("consume").config(coroutineTestScope = true) {
        test("joins the group and hands new entries to the consumer") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            server.reads += read(listOf(payload(FIRST to FIRST_VALUE), payload(SECOND to SECOND_VALUE)))
            val queue = server.texts { meters = recording.meters }

            queue.taken(count = 2) shouldBe listOf(delivered(FIRST to FIRST_VALUE), delivered(SECOND to SECOND_VALUE))
            server.scripted.words(XGROUP) shouldBe listOf(XGROUP, "CREATE", STREAM, GROUP, "0-0", "MKSTREAM")
            server.scripted.words("XREADGROUP") shouldBe listOf(
                "XREADGROUP", "GROUP", GROUP, QueueServer.CONSUMER, "COUNT", "16", "BLOCK", "5000", "STREAMS", STREAM,
                ">",
            )
            server.scripted.words(
                "XPENDING",
            ) shouldBe listOf("XPENDING", STREAM, GROUP, "IDLE", "30000", "-", "+", "16")
            recording.counted("queue:delivered") shouldBe 2
        }

        test("joins a group that already exists") {
            val server = QueueServer().installed()
            server.groups += Reply.Error(BUSY_GROUP)
            server.reads += read(listOf(payload(FIRST to FIRST_VALUE)))

            server.texts().taken(count = 1) shouldBe listOf(delivered(FIRST to FIRST_VALUE))
        }

        test("claims stale entries again and buries exhausted ones") {
            val server = QueueServer().installed()
            server.pendings += Reply.Elements(
                listOf(pending(id = FIRST, deliveries = 5), pending(id = SECOND, deliveries = 2)),
            )
            server.claims += Reply.Elements(listOf(payload(SECOND to "stale"), payload(THIRD to "stranger")))

            server.texts().taken(count = 2) shouldBe
                listOf(delivered(SECOND to "stale", attempt = 3), delivered(THIRD to "stranger"))
            server.scripted.words("XCLAIM") shouldBe
                listOf("XCLAIM", STREAM, GROUP, QueueServer.CONSUMER, "30000", SECOND)
            server.scripted.argv(QueueScripts.bury) shouldBe listOf(GROUP, FIRST, "5", "exhausted")
        }

        test("buries entries it cannot read") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            server.reads += read(
                listOf(entry(FIRST, listOf("other", "x")), payload(SECOND to "seven"), payload(THIRD to "broken")),
            )
            server.reads += read(listOf(payload("4-0" to "7")))
            val codec = Codecs.codec(encoder = { value: Long -> value.toString().encodeToByteString() }) { bytes ->
                check(bytes.size < LONGEST_PAYLOAD) { "the codec broke" }
                Codecs.long.decode(bytes)
            }
            val queue = server.queue(codec) { events = recording.bus }

            queue.taken(count = 1) shouldBe listOf(delivered("4-0" to DECODED))

            val reasons = server.scripted.calls(QueueScripts.bury).map { call -> call.argv }
            reasons shouldBe listOf(
                listOf(GROUP, FIRST, "1", UNREADABLE),
                listOf(GROUP, SECOND, "1", UNREADABLE),
                listOf(GROUP, THIRD, "1", UNREADABLE),
            )
            val events = recording.events(count = 3)
            events.toSet() shouldBe setOf(PatternEvent.DeadLettered("jobs", DeadLetterReason.Unreadable))
        }

        test("pauses after a failure and reads again") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            server.groups += LOADING
            server.groups += LOADING
            server.reads += read(listOf(payload(FIRST to FIRST_VALUE)))
            server.reads += LOADING
            server.reads += read(listOf(payload(SECOND to SECOND_VALUE)))
            val queue = server.texts {
                backoff = fixed(PAUSE)
                events = recording.bus
                meters = recording.meters
            }

            queue.taken(count = 2) shouldBe listOf(delivered(FIRST to FIRST_VALUE), delivered(SECOND to SECOND_VALUE))

            recording.events(count = 3) shouldBe listOf(
                PatternEvent.ConsumerInterrupted(source = "jobs", failure = LOADING_FAILURE, attempt = 1),
                PatternEvent.ConsumerInterrupted(source = "jobs", failure = LOADING_FAILURE, attempt = 2),
                PatternEvent.ConsumerInterrupted(source = "jobs", failure = LOADING_FAILURE, attempt = 1),
            )
            recording.counted("queue:interrupted") shouldBe INTERRUPTIONS
        }

        test("reads again once a broken connection is back") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            server.reads += read(listOf(payload(FIRST to FIRST_VALUE)))
            server.scripted.outage = ClientFailure.Closed
            val queue = server.texts {
                backoff = fixed(PAUSE)
                events = recording.bus
            }

            val deliveries = async { queue.taken(count = 1) }
            testScheduler.advanceTimeBy(1_500.milliseconds)
            server.scripted.outage = null

            deliveries.await() shouldBe listOf(delivered(FIRST to FIRST_VALUE))
            recording.events(count = 2) shouldBe listOf(
                PatternEvent.ConsumerInterrupted(source = "jobs", failure = ClientFailure.Closed, attempt = 1),
                PatternEvent.ConsumerInterrupted(source = "jobs", failure = ClientFailure.Closed, attempt = 2),
            )
        }

        test("hands an entry of a batch on only within half its visibility timeout") {
            val recording = Recording(backgroundScope)
            val server = QueueServer().installed()
            server.reads += read(
                listOf(payload(FIRST to FIRST_VALUE), payload(SECOND to SECOND_VALUE), payload(THIRD to "third")),
            )
            server.reads += read(listOf(payload(FOURTH to "fourth")))
            server.reads += read(listOf(payload(FIFTH to "fifth")))
            val queue = server.texts {
                blockTimeout = 1.seconds
                visibilityTimeout = 10.seconds
                timeSource = testScheduler.timeSource
                meters = recording.meters
            }
            val start = testScheduler.currentTime
            val received = mutableListOf<Duration>()

            val first = queue.consume().take(2)
            val slow = first.onEach {
                received += testScheduler.since(start)
                delay(12.seconds)
            }
            val deliveries = slow.toList()

            deliveries shouldBe listOf(delivered(FIRST to FIRST_VALUE), delivered(FIFTH to "fifth"))
            received shouldBe listOf(1.seconds, 13.seconds)
            recording.counted("queue:delivered") shouldBe OFFERED
            recording.counted("queue:expired") shouldBe EXPIRED
        }

        test("hands on nothing when a reclaim fails") {
            val server = QueueServer().installed()
            server.pendings += LOADING
            server.reads += read(listOf(payload(FIRST to FIRST_VALUE)))
            val queue = server.texts { backoff = fixed(PAUSE) }

            queue.taken(count = 1) shouldBe listOf(delivered(FIRST to FIRST_VALUE))
            server.scripted.named(XGROUP).size shouldBe 2
        }
    }

    context("the queue").config(coroutineTestScope = true) {
        test("names its streams and shows no payload") {
            val server = QueueServer().installed()
            val queue = server.texts()

            queue.stream shouldBe Key.of(STREAM)
            queue.deadLetters shouldBe Key.of(DEAD)
            queue.toString() shouldBe "Queue(jobs, workers)"
            delivered(FIRST to "secret", attempt = 2).toString() shouldBe "Delivery(1-0, attempt=2)"
            checkEquality(
                { delivered(FIRST to JOB) },
                delivered(SECOND to JOB),
                delivered(FIRST to "other"),
                delivered(FIRST to JOB, attempt = 2),
            )
            DeadLetterReason.entries.map(DeadLetterReason::id) shouldBe listOf("exhausted", "rejected", UNREADABLE)
        }
    }
})
