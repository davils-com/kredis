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

package com.davils.kredis.core.internal.resilience

import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.FailureClass
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.failure.RejectionKind
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

private val TRANSIENT: Set<FailureClass> = setOf(FailureClass.Transient)

class RetryPolicyTest : FunSpec({
    context("the retried classes") {
        test("depend on what running the command twice does") {
            val cautious = RetryPolicy(isUncertainRetried = false)
            cautious.retried(Safety.ReadOnly) shouldBe setOf(FailureClass.Transient, FailureClass.Uncertain)
            cautious.retried(Safety.Idempotent) shouldBe TRANSIENT
            cautious.retried(Safety.Unsafe) shouldBe TRANSIENT
            RetryPolicy(isUncertainRetried = true).retried(Safety.Idempotent) shouldBe
                setOf(FailureClass.Transient, FailureClass.Uncertain)
        }
    }

    context("a failure") {
        test("is retried only when it may succeed and its class is retried") {
            val retried = setOf(FailureClass.Transient, FailureClass.Uncertain)
            RetryPolicy.isRetryable(ClientFailure.Server(ErrorCode.Loading), TRANSIENT) shouldBe true
            RetryPolicy.isRetryable(ClientFailure.Server(ErrorCode.WrongType), retried) shouldBe false
            RetryPolicy.isRetryable(ClientFailure.Connection(Phase.Connect), TRANSIENT) shouldBe true
            RetryPolicy.isRetryable(ClientFailure.Connection(Phase.Reply), TRANSIENT) shouldBe false
            RetryPolicy.isRetryable(ClientFailure.Timeout(1.seconds, Phase.Reply), retried) shouldBe true
            RetryPolicy.isRetryable(ClientFailure.Protocol(), retried) shouldBe true
            RetryPolicy.isRetryable(ClientFailure.Unavailable(UnavailableReason.SlotUnserved), TRANSIENT) shouldBe true
            listOf(
                ClientFailure.Rejected(RejectionKind.Saturated),
                ClientFailure.Closed,
                ClientFailure.Invalid(ClientBuilder().validate()),
                ClientFailure.Unsupported(UnsupportedReason.TooLarge),
                ClientFailure.Decode("GET"),
                ClientFailure.Tls(),
            ).forEach { failure -> RetryPolicy.isRetryable(failure, retried) shouldBe false }
        }

        test("counts against the breaker only when the server or the network is at fault") {
            RetryPolicy.isServerFault(ClientFailure.Connection(Phase.Reply)) shouldBe true
            RetryPolicy.isServerFault(ClientFailure.Tls()) shouldBe true
            RetryPolicy.isServerFault(ClientFailure.Timeout(1.seconds, Phase.Reply)) shouldBe true
            RetryPolicy.isServerFault(ClientFailure.Protocol()) shouldBe true
            RetryPolicy.isServerFault(ClientFailure.Server(ErrorCode.Busy)) shouldBe true
            RetryPolicy.isServerFault(ClientFailure.Server(ErrorCode.WrongType)) shouldBe false
            RetryPolicy.isServerFault(ClientFailure.Unavailable(UnavailableReason.NoPrimary)) shouldBe false
            listOf(
                ClientFailure.Rejected(RejectionKind.Saturated),
                ClientFailure.Closed,
                ClientFailure.Invalid(ClientBuilder().validate()),
                ClientFailure.Unsupported(UnsupportedReason.TooLarge),
                ClientFailure.Decode("GET"),
            ).forEach { failure -> RetryPolicy.isServerFault(failure) shouldBe false }
        }
    }
})
