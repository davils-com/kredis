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

package com.davils.kredis.timeseries.internal

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlinx.io.bytestring.encodeToByteString

internal object Scalars {
    private val fields = Decoders.map(Decoders.text, Decoders.reply)

    fun fieldsOf(reply: Reply): Map<String, Reply>? = decodedOf(fields.decode(reply))

    fun labelsOf(reply: Reply): Map<String, String>? {
        val keyed = keyedOf(reply) ?: return null
        val read = keyed.map { (name, values) -> labelOf(name, values) }
        return allOf(read)?.toMap()
    }

    fun keyedOf(reply: Reply): List<Pair<Reply, List<Reply>>>? {
        val pairs = mappedOf(reply) ?: Decoders.itemsOf(reply)?.map(::rowOf)
        return pairs?.let(::allOf)
    }

    fun keyOf(reply: Reply): Key? {
        val bulk = reply as? Reply.Bulk
        if (bulk != null) return Key(bulk.value)
        return textOf(reply)?.let(Key::of)
    }

    fun textOf(reply: Reply): String? = decodedOf(Decoders.text.decode(reply))

    fun longOf(reply: Reply): Long? {
        val integer = (reply as? Reply.Integer)?.value
        return integer ?: textOf(reply)?.toLongOrNull()
    }

    fun doubleOf(reply: Reply): Double? {
        val status = reply as? Reply.Status
        val number = status?.let { found -> Reply.Bulk(found.text.encodeToByteString()) } ?: reply
        return decodedOf(Decoders.decimal.decode(number))
    }

    fun <T : Any> resultOf(value: T?, expected: String, reply: Reply): DecodeResult<T> {
        if (value == null) return Decoders.rejected(expected, reply)
        return Decoders.decoded(value)
    }

    fun <T : Any> allOf(items: List<T?>): List<T>? {
        val found = items.filterNotNull()
        return found.takeIf { found.size == items.size }
    }

    fun <A : Any, B : Any> both(first: A?, second: B?): Pair<A, B>? {
        if (first == null || second == null) return null
        return first to second
    }

    private fun labelOf(name: Reply, values: List<Reply>): Pair<String, String>? {
        val value = values.singleOrNull()?.let(::textOf)
        return both(first = textOf(name), second = value)
    }

    private fun mappedOf(reply: Reply): List<Pair<Reply, List<Reply>>?>? {
        val entries = reply as? Reply.Entries ?: return null
        return entries.items.map { entry -> partsOf(entry.value)?.let { parts -> entry.key to parts } }
    }

    private fun partsOf(reply: Reply): List<Reply>? =
        Decoders.itemsOf(reply) ?: listOf(reply).takeIf { textOf(reply) != null }

    private fun rowOf(reply: Reply): Pair<Reply, List<Reply>>? {
        val items = Decoders.itemsOf(reply).orEmpty()
        val key = items.firstOrNull()?.takeIf { first -> textOf(first) != null }
        return key?.let { found -> found to items.drop(1) }
    }

    private fun <T> decodedOf(result: DecodeResult<T>): T? = (result as? DecodeResult.Decoded)?.value
}
