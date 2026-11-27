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

package com.davils.kredis.core.fixture

import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.alphanumeric
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.numericDouble
import io.kotest.property.arbitrary.string
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal const val MARKER: String = "zq"

private const val MAX_TEXT: Int = 12
private const val MAX_BYTES: Int = 24
private const val MAX_WIDTH: Int = 3

private val words: Arb<String> = Arb.string(0..MAX_TEXT, Codepoint.alphanumeric()).map { text -> MARKER + text }

private val payloads: Arb<ByteString> = Arb.byteArray(Arb.int(0..MAX_BYTES), Arb.byte()).map { bytes ->
    ByteString(MARKER.encodeToByteArray() + bytes)
}

private val scalars: Arb<Reply> = Arb.choice(
    words.map(Reply::Status),
    words.map { text -> Reply.Error("ERR $text") },
    Arb.long().map(Reply::Integer),
    words.map { text -> Reply.Bulk(text.encodeToByteString()) },
    payloads.map(Reply::Bulk),
    words.map { text -> Reply.Verbatim(format = "txt", text = text) },
    Arb.constant(Reply.Nil),
    Arb.boolean().map(Reply::Bool),
    Arb.numericDouble().map(Reply::Decimal),
    Arb.long().map { number -> Reply.BigNumber(number.toString()) },
)

internal fun replies(depth: Int = MAX_WIDTH): Arb<Reply> {
    if (depth == 0) return scalars
    val inner = replies(depth - 1)
    val items = Arb.list(inner, 0..MAX_WIDTH)
    val entries = Arb.list(Arb.bind(inner, inner) { key, value -> ReplyEntry(key = key, value = value) }, 0..MAX_WIDTH)
    return Arb.choice(
        scalars,
        items.map(Reply::Elements),
        items.map(Reply::Members),
        items.map(Reply::Push),
        entries.map(Reply::Entries),
    )
}
