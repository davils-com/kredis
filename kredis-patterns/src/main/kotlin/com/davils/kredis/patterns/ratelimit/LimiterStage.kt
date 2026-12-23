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

package com.davils.kredis.patterns.ratelimit

import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.Stage
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure

/**
 * A [RateLimiter] as a [Stage] of kontinuity: every call takes [permits] permits of [key] first and runs only when
 * they are allowed. The stage never waits; it refuses a denied call, and a call whose permits Redis could not decide
 * on, with a [RateLimitedException], which kontinuity treats as a rejection that a circuit breaker never records. It
 * is safe to use from many coroutines at once.
 *
 * @property name the name of the stage.
 * @param limiter the limiter.
 * @property key the key every call counts against.
 * @property permits how many permits every call takes.
 * @since 1.0.0
 */
public class LimiterStage internal constructor(
    override val name: InstanceName,
    private val limiter: RateLimiter,
    public val key: String,
    public val permits: Long,
) : Stage {
    override val kind: ResilienceKind get() = ResilienceKind.RateLimiter

    /**
     * Takes the permits and runs [block].
     *
     * @param T the type of the result.
     * @param block the protected call.
     * @return the result of [block].
     * @throws RateLimitedException if the permits are denied or Redis could not decide on them.
     * @since 1.0.0
     */
    override suspend fun <T> execute(block: suspend () -> T): T {
        val refusal = refusalOf(limiter.acquire(key, permits))
        if (refusal != null) throw refusal
        return block()
    }

    override fun toString(): String = "LimiterStage($name, permits=$permits)"

    private fun refusalOf(decided: Outcome<RateDecision, ClientFailure>): RateLimitedException? = when (decided) {
        is Outcome.Success -> deniedOf(decided.value)
        is Outcome.Failure -> RateLimitedException(instance = name, retryAfter = null, failure = decided.failure)
    }

    private fun deniedOf(decision: RateDecision): RateLimitedException? = when (decision) {
        is RateDecision.Allowed -> {
            null
        }

        is RateDecision.Denied -> {
            RateLimitedException(
                instance = name,
                retryAfter = decision.retryAfter,
                failure = null,
            )
        }
    }
}
