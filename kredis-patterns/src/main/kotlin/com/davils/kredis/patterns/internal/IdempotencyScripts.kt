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

import com.davils.kredis.core.command.Value
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.scripting.Script
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

internal object IdempotencyScripts {
    private const val PAIR: Int = 2

    private val codes: Map<String, ClaimCode> = ClaimCode.entries.associateBy { code -> code.token }

    private val pair: Decoder<List<ByteString>> = Lua.sized(Decoders.bytes, PAIR)

    val claim: Script<ClaimReply> = Script(
        source = Lua.source(
            "local state = redis.call('HMGET', KEYS[1], 'owner', 'done', 'value')",
            "if state[2] == '1' then",
            "  return {'2', state[3]}",
            "end",
            "if state[1] then",
            "  return {'1', ''}",
            "end",
            "redis.call('HSET', KEYS[1], 'owner', ARGV[1])",
            "redis.call('PEXPIRE', KEYS[1], ARGV[2])",
            "return {'0', ''}",
        ),
        decoder = Decoder(::claimOf),
    )

    val complete: Script<Boolean> = Script(
        source = Lua.source(
            "if redis.call('HGET', KEYS[1], 'owner') ~= ARGV[1] or redis.call('HGET', KEYS[1], 'done') == '1' then",
            "  return 0",
            "end",
            "redis.call('HSET', KEYS[1], 'done', '1', 'value', ARGV[2])",
            "redis.call('PEXPIRE', KEYS[1], ARGV[3])",
            "return 1",
        ),
        decoder = Decoders.boolean,
    )

    val abandon: Script<Boolean> = Script(
        source = Lua.source(
            "if redis.call('HGET', KEYS[1], 'owner') == ARGV[1] and redis.call('HGET', KEYS[1], 'done') ~= '1' then",
            "  return redis.call('DEL', KEYS[1])",
            "end",
            "return 0",
        ),
        decoder = Decoders.boolean,
    )

    private fun claimOf(reply: Reply): DecodeResult<ClaimReply> = when (val decoded = pair.decode(reply)) {
        is DecodeResult.Decoded -> claimOf(decoded.value, reply)
        is DecodeResult.Rejected -> decoded
    }

    private fun claimOf(items: List<ByteString>, reply: Reply): DecodeResult<ClaimReply> {
        val (code, value) = items
        val known = codes[code.decodeToString()] ?: return Decoders.rejected("a claim code", reply)
        return Decoders.decoded(ClaimReply(known, Value(value)))
    }
}
