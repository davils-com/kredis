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

package com.davils.kredis.commands.sortedset

import com.davils.kredis.core.codec.Numbers
import com.davils.kredis.core.command.CommandBuilder
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.buildByteString

private const val INCLUSIVE: Byte = '['.code.toByte()
private const val EXCLUSIVE: Byte = '('.code.toByte()
private const val OPEN: String = "("
private const val LIMIT: String = "LIMIT"

internal fun CommandBuilder.score(bound: ScoreBound) {
    when (bound) {
        is ScoreBound.Inclusive -> token(Numbers.text(bound.score))
        is ScoreBound.Exclusive -> token(OPEN + Numbers.text(bound.score))
        ScoreBound.Lowest -> token("-inf")
        ScoreBound.Highest -> token("+inf")
    }
}

internal fun CommandBuilder.lex(bound: LexBound) {
    when (bound) {
        is LexBound.Inclusive -> bytes(prefixed(INCLUSIVE, bound.value.bytes))
        is LexBound.Exclusive -> bytes(prefixed(EXCLUSIVE, bound.value.bytes))
        LexBound.Lowest -> token("-")
        LexBound.Highest -> token("+")
    }
}

internal fun CommandBuilder.range(range: Range, isReversed: Boolean) {
    when (range) {
        is Range.ByIndex -> {
            number(range.start)
            number(range.stop)
        }

        is Range.ByScore -> {
            ordered(isReversed = isReversed, low = { score(range.min) }, high = { score(range.max) })
            token("BYSCORE")
        }

        is Range.ByLex -> {
            ordered(isReversed = isReversed, low = { lex(range.min) }, high = { lex(range.max) })
            token("BYLEX")
        }
    }
}

internal fun CommandBuilder.limited(range: Range) {
    val limit = limitOf(range) ?: return
    token(LIMIT)
    number(limit.offset)
    number(limit.count)
}

private fun limitOf(range: Range): Limit? = when (range) {
    is Range.ByIndex -> null
    is Range.ByScore -> range.limit
    is Range.ByLex -> range.limit
}

private inline fun CommandBuilder.ordered(
    isReversed: Boolean,
    low: CommandBuilder.() -> Unit,
    high: CommandBuilder.() -> Unit,
) {
    if (isReversed) {
        high()
        low()
        return
    }
    low()
    high()
}

private fun prefixed(prefix: Byte, bytes: ByteString): ByteString = buildByteString(bytes.size + 1) {
    append(prefix)
    append(bytes.toByteArray())
}
