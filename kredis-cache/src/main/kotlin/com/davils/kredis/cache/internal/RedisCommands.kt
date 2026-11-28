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

package com.davils.kredis.cache.internal

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

internal object RedisCommands {
    private const val CURSOR_START: String = "0"

    private val page: Decoder<Pair<String, List<ByteString>>> = Decoder(::pageOf)

    val start: String get() = CURSOR_START

    fun get(key: Key): Command<ByteString?> = command("GET", Decoders.nullable(Decoders.bytes), Safety.ReadOnly) {
        key(key)
    }

    fun getFromPrimary(key: Key): Command<ByteString?> =
        command("GET", Decoders.nullable(Decoders.bytes), Safety.Idempotent) {
            key(key)
        }

    fun set(key: Key, value: ByteString, lifetime: Duration): Command<Unit> =
        command("SET", Decoders.ok, Safety.Unsafe) {
            key(key)
            value(Value(value))
            token("PX")
            number(lifetime.inWholeMilliseconds.coerceAtLeast(1L))
        }

    fun setAbsent(key: Key, value: ByteString, lifetime: Duration): Command<Unit?> =
        command("SET", Decoders.nullable(Decoders.ok), Safety.Unsafe) {
            key(key)
            value(Value(value))
            token("PX")
            number(lifetime.inWholeMilliseconds.coerceAtLeast(1L))
            token("NX")
        }

    fun unlink(keys: List<Key>): Command<Long> = command("UNLINK", Decoders.integer, Safety.Idempotent) { keys(keys) }

    fun scan(cursor: String, pattern: String, count: Long): Command<Pair<String, List<ByteString>>> =
        command("SCAN", page, Safety.ReadOnly) {
            token(cursor)
            token("MATCH")
            token(pattern)
            token("COUNT")
            number(count)
        }

    fun isEnd(cursor: String): Boolean = cursor == CURSOR_START

    private fun pageOf(reply: Reply): DecodeResult<Pair<String, List<ByteString>>> {
        val items = Decoders.itemsOf(reply)
        val cursor = items?.firstOrNull()?.let(Decoders.text::decode) as? DecodeResult.Decoded
        val keys = items?.getOrNull(1)?.let(Decoders.list(Decoders.bytes)::decode) as? DecodeResult.Decoded
        if (cursor == null || keys == null) return Decoders.rejected("a page of a scan", reply)
        return Decoders.decoded(cursor.value to keys.value)
    }
}
