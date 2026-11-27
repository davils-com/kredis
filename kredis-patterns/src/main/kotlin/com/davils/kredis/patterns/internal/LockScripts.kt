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

import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.scripting.Script
import kotlin.time.Duration.Companion.milliseconds

internal object LockScripts {
    private const val GRANTED: Long = 1
    private const val PAIR: Int = 2

    val acquire: Script<LockGrant> = Script(
        source = Lua.source(
            "if redis.call('SET', KEYS[1], ARGV[1], 'NX', 'PX', ARGV[2]) then",
            "  return {1, redis.call('INCR', KEYS[2])}",
            "end",
            "return {0, redis.call('PTTL', KEYS[1])}",
        ),
        decoder = Decoders.mapped(Lua.sized(Decoders.integer, PAIR), ::grantOf),
    )

    val renew: Script<Boolean> = Script(
        source = Lua.source(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then",
            "  return redis.call('PEXPIRE', KEYS[1], ARGV[2])",
            "end",
            "return 0",
        ),
        decoder = Decoders.boolean,
    )

    val release: Script<Boolean> = Script(
        source = Lua.source(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then",
            "  redis.call('DEL', KEYS[1])",
            "  redis.call('PUBLISH', ARGV[2], 'released')",
            "  return 1",
            "end",
            "return 0",
        ),
        decoder = Decoders.boolean,
    )

    private fun grantOf(values: List<Long>): LockGrant {
        val (flag, number) = values
        if (flag == GRANTED) return LockGrant.Granted(number)
        return LockGrant.Held(number.milliseconds)
    }
}
