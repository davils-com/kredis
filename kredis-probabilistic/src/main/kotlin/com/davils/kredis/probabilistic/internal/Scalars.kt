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

package com.davils.kredis.probabilistic.internal

import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply

internal object Scalars {
    private val fields = Decoders.map(Decoders.text, Decoders.reply)

    fun fieldsOf(reply: Reply): Map<String, Reply>? = decodedOf(fields.decode(reply))

    fun longOf(reply: Reply): Long? {
        val integer = (reply as? Reply.Integer)?.value
        return integer ?: doubleOf(reply)?.toLong()
    }

    fun doubleOf(reply: Reply): Double? = decodedOf(Decoders.decimal.decode(reply))

    fun <T : Any> resultOf(value: T?, expected: String, reply: Reply): DecodeResult<T> {
        if (value == null) return Decoders.rejected(expected, reply)
        return Decoders.decoded(value)
    }

    fun <T : Any> allOf(items: List<T?>): List<T>? {
        val found = items.filterNotNull()
        return found.takeIf { found.size == items.size }
    }

    private fun <T> decodedOf(result: DecodeResult<T>): T? = (result as? DecodeResult.Decoded)?.value
}
