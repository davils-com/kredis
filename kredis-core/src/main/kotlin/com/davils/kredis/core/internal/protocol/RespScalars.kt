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

package com.davils.kredis.core.internal.protocol

import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

internal object RespScalars {
    private val numbers: Map<String, Double> = mapOf(
        "inf" to Double.POSITIVE_INFINITY,
        "+inf" to Double.POSITIVE_INFINITY,
        "-inf" to Double.NEGATIVE_INFINITY,
        "nan" to Double.NaN,
    )
    private val booleans: Map<String, Boolean> = mapOf(RespMarkers.TRUE to true, RespMarkers.FALSE to false)
    private val bigNumber = Regex("-?[0-9]+")
    private val decimal = Regex("[+-]?([0-9]+(\\.[0-9]*)?|\\.[0-9]+)([eE][+-]?[0-9]+)?")

    fun integer(body: String): RespRead {
        val value = body.toLongOrNull() ?: return RespRead.Malformed("an integer is malformed")
        return RespRead.Frame(Reply.Integer(value))
    }

    fun bool(body: String): RespRead {
        val isTrue = booleans[body] ?: return RespRead.Malformed("a boolean is malformed")
        return RespRead.Frame(Reply.Bool(isTrue))
    }

    fun decimal(body: String): RespRead {
        val value = numbers[body.lowercase()] ?: body.takeIf(decimal::matches)?.toDoubleOrNull()
        if (value == null) return RespRead.Malformed("a double is malformed")
        return RespRead.Frame(Reply.Decimal(value))
    }

    fun big(body: String): RespRead {
        if (!bigNumber.matches(body)) return RespRead.Malformed("a big number is malformed")
        return RespRead.Frame(Reply.BigNumber(body))
    }

    fun bulkError(bytes: ByteString): Reply = Reply.Error(bytes.decodeToString())

    fun verbatim(bytes: ByteString): Reply {
        val text = bytes.decodeToString()
        if (text.length < RespMarkers.VERBATIM_PREFIX) return Reply.Verbatim(format = "", text = text)
        return Reply.Verbatim(
            format = text.substring(startIndex = 0, endIndex = RespMarkers.VERBATIM_PREFIX - 1),
            text = text.substring(RespMarkers.VERBATIM_PREFIX),
        )
    }

    fun entries(items: List<Reply>): Reply = Reply.Entries(
        items.chunked(2) { pair -> ReplyEntry(key = pair[0], value = pair[1]) },
    )

    fun sizeOf(body: String, maximum: Long, kind: String): SizeRead {
        val size = body.toLongOrNull() ?: return SizeRead.Invalid("the size of a $kind is malformed")
        return SizeRead.Null.takeIf { size == RespMarkers.NULL_LENGTH }
            ?: SizeRead.Invalid("the size of a $kind is negative").takeIf { size < 0 }
            ?: SizeRead.Invalid("a $kind of $size exceeds $maximum").takeIf { size > maximum }
            ?: SizeRead.Size(size.toInt())
    }
}
