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

package com.davils.kredis.probabilistic.fixture

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.encodeToByteString

internal fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

internal fun list(vararg elements: Reply): Reply = Reply.Elements(elements.toList())

internal fun number(value: Long): Reply = Reply.Integer(value)

internal fun decimal(value: Double): Reply = Reply.Decimal(value)

internal fun map(vararg pairs: Pair<String, Reply>): Reply =
    Reply.Entries(pairs.map { (key, value) -> ReplyEntry(bulk(key), value) })

internal fun <T> decoded(value: T): DecodeResult<T> = DecodeResult.Decoded(value)

internal fun Decoder<*>.rejectsAll(vararg replies: Reply) {
    replies.forEach { reply -> decode(reply).shouldBeInstanceOf<DecodeResult.Rejected>() }
}
