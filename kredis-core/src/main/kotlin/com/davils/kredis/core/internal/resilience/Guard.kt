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

import com.davils.kontinuity.bulkhead.BulkheadFullException
import com.davils.kontinuity.circuitbreaker.CallNotPermittedException
import com.davils.kontinuity.core.CallTimeoutException
import com.davils.kontinuity.core.Stage
import com.davils.kontinuity.ratelimiter.RequestNotPermittedException
import com.davils.kontinuity.retry.Retry
import com.davils.kontinuity.timelimiter.TimeLimiter
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.FailureClass
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.failure.RejectionKind
import kotlin.time.Duration

internal class Guard(
    private val retrying: Retry?,
    private val protections: List<Stage>,
    private val limiter: TimeLimiter?,
    private val limit: Duration?,
    private val phase: Phase,
) {
    suspend fun <T> run(
        retried: Set<FailureClass>,
        block: suspend () -> Outcome<T, ClientFailure>,
    ): Outcome<T, ClientFailure> {
        val attempt = try {
            guarded { attempted(retried, block) }
        } catch (_: CallNotPermittedException) {
            rejected(RejectionKind.CircuitOpen)
        } catch (_: BulkheadFullException) {
            rejected(RejectionKind.Saturated)
        } catch (_: RequestNotPermittedException) {
            rejected(RejectionKind.RateLimited)
        }
        return when (attempt) {
            is Attempt.Succeeded -> Outcome.Success(attempt.value)
            is Attempt.Failed -> Outcome.Failure(attempt.failure)
        }
    }

    suspend fun <T> connect(block: suspend () -> Outcome<T, ClientFailure>): Outcome<T, ClientFailure> =
        run(setOf(FailureClass.Transient), block)

    private suspend fun <T> guarded(block: suspend () -> Attempt<T>): Attempt<T> {
        val timed: suspend () -> Attempt<T> = { timed(block) }
        val protected = protections.foldRight(timed) { stage, inner -> { stage.execute(inner) } }
        val retry = retrying ?: return protected()
        return retry.execute(protected)
    }

    private suspend fun <T> timed(block: suspend () -> Attempt<T>): Attempt<T> {
        val current = limiter ?: return block()
        return try {
            current.execute(block)
        } catch (_: CallTimeoutException) {
            Attempt.Failed(ClientFailure.Timeout(limit ?: Duration.ZERO, phase), isRetryable = false)
        }
    }

    private suspend fun <T> attempted(
        retried: Set<FailureClass>,
        block: suspend () -> Outcome<T, ClientFailure>,
    ): Attempt<T> = when (val outcome = block()) {
        is Outcome.Success -> Attempt.Succeeded(outcome.value)
        is Outcome.Failure -> Attempt.Failed(outcome.failure, RetryPolicy.isRetryable(outcome.failure, retried))
    }

    private fun rejected(kind: RejectionKind): Attempt.Failed =
        Attempt.Failed(ClientFailure.Rejected(kind), isRetryable = false)
}
