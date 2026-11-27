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

package com.davils.kredis.patterns

import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.fixture.LOADING_FAILURE
import com.davils.kredis.patterns.fixture.checkEquality
import com.davils.kredis.patterns.lock.Leadership
import com.davils.kredis.patterns.lock.LockFailure
import com.davils.kredis.patterns.queue.DeadLetterReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val SOURCE: String = "kredis:lock:"
private const val OTHER: String = "other:"

class ValuesTest : FunSpec({
    context("the events") {
        test("equal events of the same kind and content") {
            checkEquality({ PatternEvent.LeaseLost(SOURCE) }, PatternEvent.LeaseLost(OTHER))
            checkEquality(
                { PatternEvent.RenewalFailed(SOURCE, LOADING_FAILURE) },
                PatternEvent.RenewalFailed(OTHER, LOADING_FAILURE),
                PatternEvent.RenewalFailed(SOURCE, ClientFailure.Closed),
            )
            checkEquality(
                { PatternEvent.LeadershipChanged(SOURCE, isLeading = true) },
                PatternEvent.LeadershipChanged(OTHER, isLeading = true),
                PatternEvent.LeadershipChanged(SOURCE, isLeading = false),
            )
            PatternEvent.ResultUnstored(SOURCE, LOADING_FAILURE).hashCode() shouldBe
                PatternEvent.ResultUnstored(SOURCE, LOADING_FAILURE).hashCode()
            checkEquality(
                { PatternEvent.ResultUnstored(SOURCE, null) },
                PatternEvent.ResultUnstored(OTHER, null),
                PatternEvent.ResultUnstored(SOURCE, LOADING_FAILURE),
            )
            checkEquality(
                { PatternEvent.ConsumerInterrupted(SOURCE, LOADING_FAILURE, 1) },
                PatternEvent.ConsumerInterrupted(OTHER, LOADING_FAILURE, 1),
                PatternEvent.ConsumerInterrupted(SOURCE, ClientFailure.Closed, 1),
                PatternEvent.ConsumerInterrupted(SOURCE, LOADING_FAILURE, 2),
            )
            checkEquality(
                { PatternEvent.DeadLettered(SOURCE, DeadLetterReason.Rejected) },
                PatternEvent.DeadLettered(OTHER, DeadLetterReason.Rejected),
                PatternEvent.DeadLettered(SOURCE, DeadLetterReason.Exhausted),
            )
        }

        test("name their source and failure but nothing of a call") {
            PatternEvent.LeaseLost(SOURCE).toString() shouldBe "LeaseLost(source=kredis:lock:)"
            PatternEvent.RenewalFailed(SOURCE, ClientFailure.Closed).toString() shouldBe
                "RenewalFailed(source=kredis:lock:, failure=Closed)"
            PatternEvent.LeadershipChanged(SOURCE, isLeading = true).toString() shouldBe
                "LeadershipChanged(source=kredis:lock:, isLeading=true)"
            PatternEvent.ResultUnstored(SOURCE, null).toString() shouldBe
                "ResultUnstored(source=kredis:lock:, failure=none)"
            PatternEvent.ResultUnstored(SOURCE, ClientFailure.Closed).toString() shouldBe
                "ResultUnstored(source=kredis:lock:, failure=Closed)"
            val interrupted = PatternEvent.ConsumerInterrupted(
                source = SOURCE,
                failure = ClientFailure.Closed,
                attempt = 3,
            )
            interrupted.toString() shouldBe
                "ConsumerInterrupted(source=kredis:lock:, failure=Closed, attempt=3)"
            PatternEvent.DeadLettered(SOURCE, DeadLetterReason.Unreadable).toString() shouldBe
                "DeadLettered(source=kredis:lock:, reason=Unreadable)"
            PatternEvent.TOPIC.name.toString() shouldBe "kredis.patterns"
        }
    }

    context("locks and leadership") {
        test("equal failures and leaderships of the same kind and content") {
            checkEquality({ LockFailure.Failed(LOADING_FAILURE) }, LockFailure.Failed(ClientFailure.Closed))
            checkEquality({ Leadership.Leading(1) }, Leadership.Leading(2))
            LockFailure.Busy.toString() shouldBe "Busy"
            LockFailure.Lost.toString() shouldBe "Lost"
            LockFailure.Failed(ClientFailure.Closed).toString() shouldBe "Failed(Closed)"
            Leadership.Leading(fencingToken = 7).toString() shouldBe "Leading"
            Leadership.Following.toString() shouldBe "Following"
            Leadership.Lost.toString() shouldBe "Lost"
        }
    }
})
