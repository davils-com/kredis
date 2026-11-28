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
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.onFailure
import com.davils.kore.core.outcome.onSuccess
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.internal.Lua
import com.davils.kredis.patterns.internal.Outcomes
import com.davils.kredis.patterns.internal.RateRequest
import com.davils.kredis.patterns.internal.RateScripts
import com.davils.kredis.patterns.internal.Telemetry
import com.davils.kredis.patterns.internal.Tokens
import com.davils.kredis.scripting.Script
import com.davils.kredis.scripting.evaluate

/**
 * A rate limiter in Redis, shared by every process that names the same prefix and the same limit: each key has a
 * count of its own, kept atomically by a Lua script with the clock of the server, so the clocks of the processes do
 * not matter. The key in Redis is the prefix, `bucket` or `window`, the permits, the period in microseconds and the
 * key, joined by colons, so two limiters with different limits on one key never share or refill each other's count,
 * while equal limits share it across processes; a hash tag in the key, such as `{tenant}`, still decides the slot in
 * a cluster. A
 * request never waits; a denied one says when to ask again. The script is never tried again once it may have reached
 * the server, so a failure of Redis may leave a permit spent. A limiter is safe to use from many coroutines at once.
 *
 * @property configuration the configuration.
 * @param commands what runs the scripts, such as a client.
 * @since 1.0.0
 */
public class RateLimiter internal constructor(
    public val configuration: RateLimiterConfiguration,
    private val commands: Commands,
) {
    private val base: String = baseOf(configuration)

    private val telemetry = Telemetry(
        pattern = Telemetry.RATE_LIMIT,
        source = configuration.prefix,
        registry = configuration.meters,
        bus = configuration.events,
    )

    /**
     * Takes [permits] permits of [key] if they are free now.
     *
     * @param key the key the limit counts, such as a user or an address, 1 to
     *   [com.davils.kredis.patterns.Limits.MAX_KEY_LENGTH] characters of well-formed text.
     * @param permits how many permits the request takes, from 1 to the permits of the limit; one by default.
     * @return whether the request is allowed, or why Redis could not decide; a [ClientFailure.Invalid] for an invalid
     *   key or count of permits, before anything is sent.
     * @since 1.0.0
     */
    public suspend fun acquire(key: String, permits: Long = 1): Outcome<RateDecision, ClientFailure> {
        val limit = configuration.limit
        val refusal = RateRequest(key = key, permits = permits, maximum = limit.permits).refusal()
        if (refusal != null) return Outcome.Failure(refusal)
        val decided = commands.evaluate(
            script = scriptOf(limit),
            keys = listOf(Key.of("$base$key")),
            arguments = argumentsOf(limit, permits),
        )
        decided.onSuccess { decision -> telemetry.counted(outcomeOf(decision)) }
        decided.onFailure { telemetry.counted(Outcomes.FAILED) }
        return decided
    }

    /**
     * A stage of kontinuity that takes [permits] permits of [key] before every call it runs, so this limiter can sit
     * in a policy of kontinuity next to retries and circuit breakers. A denied call and a call whose permits Redis
     * could not decide on are refused with a [RateLimitedException] without running; the limiter fails closed.
     *
     * @param name the name of the stage in kontinuity.
     * @param key the key every call of the stage counts against, checked with every call.
     * @param permits how many permits every call takes; one by default.
     * @return the stage.
     * @since 1.0.0
     */
    public fun stage(name: InstanceName, key: String, permits: Long = 1): LimiterStage =
        LimiterStage(name = name, limiter = this, key = key, permits = permits)

    override fun toString(): String = "RateLimiter(${configuration.prefix}, ${configuration.limit})"

    private fun baseOf(configuration: RateLimiterConfiguration): String {
        val limit = configuration.limit
        val kind = when (limit) {
            is RateLimit.TokenBucket -> BUCKET
            is RateLimit.SlidingWindow -> WINDOW
        }
        return "${configuration.prefix}$kind:${limit.permits}:${limit.period.inWholeMicroseconds}:"
    }

    private fun scriptOf(limit: RateLimit): Script<RateDecision> = when (limit) {
        is RateLimit.TokenBucket -> RateScripts.tokenBucket
        is RateLimit.SlidingWindow -> RateScripts.slidingWindow
    }

    private fun argumentsOf(limit: RateLimit, permits: Long): List<Value> {
        val common = listOf(Lua.number(limit.permits), Lua.micros(limit.period), Lua.number(permits))
        return when (limit) {
            is RateLimit.TokenBucket -> common
            is RateLimit.SlidingWindow -> common + Value.of(Tokens.next())
        }
    }

    private fun outcomeOf(decision: RateDecision): String = when (decision) {
        is RateDecision.Allowed -> Outcomes.ALLOWED
        is RateDecision.Denied -> Outcomes.DENIED
    }

    private companion object {
        private const val BUCKET: String = "bucket"

        private const val WINDOW: String = "window"
    }
}
