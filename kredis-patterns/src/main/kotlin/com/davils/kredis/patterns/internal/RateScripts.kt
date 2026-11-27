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

package com.davils.kredis.patterns.internal

import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.patterns.ratelimit.RateDecision
import com.davils.kredis.scripting.Script
import kotlin.time.Duration.Companion.microseconds

internal object RateScripts {
    private const val ALLOWED: Long = 1
    private const val SIZE: Int = 3

    private val decision: Decoder<RateDecision> =
        Decoders.mapped(Lua.sized(Decoders.integer, SIZE), ::decisionOf)

    val tokenBucket: Script<RateDecision> = Script(
        source = Lua.source(
            "local capacity = tonumber(ARGV[1])",
            "local period = tonumber(ARGV[2])",
            "local per = period / capacity",
            "local wanted = tonumber(ARGV[3])",
            "local time = redis.call('TIME')",
            "local now = tonumber(time[1]) * 1000000 + tonumber(time[2])",
            "local state = redis.call('HMGET', KEYS[1], 'tokens', 'stamp')",
            "local tokens = tonumber(state[1]) or capacity",
            "local stamp = tonumber(state[2]) or now",
            "tokens = math.min(capacity, tokens + math.max(0, now - stamp) / per)",
            "local allowed = 0",
            "local wait = 0",
            "if tokens >= wanted then",
            "  tokens = tokens - wanted",
            "  allowed = 1",
            "else",
            "  wait = math.ceil((wanted - tokens) * per)",
            "end",
            "local left = string.format('%.6f', tokens)",
            "redis.call('HSET', KEYS[1], 'tokens', left, 'stamp', string.format('%.0f', now))",
            "redis.call('PEXPIRE', KEYS[1], math.ceil(period / 1000) + 1)",
            "return {allowed, math.floor(tokens), wait}",
        ),
        decoder = decision,
    )

    val slidingWindow: Script<RateDecision> = Script(
        source = Lua.source(
            "local limit = tonumber(ARGV[1])",
            "local window = tonumber(ARGV[2])",
            "local wanted = tonumber(ARGV[3])",
            "local time = redis.call('TIME')",
            "local now = tonumber(time[1]) * 1000000 + tonumber(time[2])",
            "redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', string.format('%.0f', now - window))",
            "local count = redis.call('ZCARD', KEYS[1])",
            "if count + wanted <= limit then",
            "  for index = 1, wanted do",
            "    redis.call('ZADD', KEYS[1], string.format('%.0f', now), ARGV[4] .. ':' .. index)",
            "  end",
            "  redis.call('PEXPIRE', KEYS[1], math.ceil(window / 1000) + 1)",
            "  return {1, limit - count - wanted, 0}",
            "end",
            "local freed = count + wanted - limit - 1",
            "local oldest = redis.call('ZRANGE', KEYS[1], freed, freed, 'WITHSCORES')",
            "return {0, limit - count, tonumber(oldest[2]) + window - now}",
        ),
        decoder = decision,
    )

    private fun decisionOf(values: List<Long>): RateDecision {
        val (allowed, remaining, wait) = values
        if (allowed == ALLOWED) return RateDecision.Allowed(remaining)
        return RateDecision.Denied(wait.microseconds)
    }
}
