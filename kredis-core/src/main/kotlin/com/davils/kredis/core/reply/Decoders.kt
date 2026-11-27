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

package com.davils.kredis.core.reply

import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

/**
 * The decoders the commands of Kredis are built from, and the combinators to build more.
 *
 * @since 1.0.0
 */
public object Decoders {
    private const val OK: String = "OK"

    private val infinities: Map<String, Double> = mapOf(
        "inf" to Double.POSITIVE_INFINITY,
        "+inf" to Double.POSITIVE_INFINITY,
        "-inf" to Double.NEGATIVE_INFINITY,
        "nan" to Double.NaN,
    )

    private val flags: Map<Long, Boolean> = mapOf(1L to true, 0L to false)

    /**
     * The reply itself.
     *
     * @since 1.0.0
     */
    public val reply: Decoder<Reply> = Decoder { reply -> decoded(reply) }

    /**
     * The status `OK`.
     *
     * @since 1.0.0
     */
    public val ok: Decoder<Unit> = Decoder(::okOf)

    /**
     * Any reply, ignored.
     *
     * @since 1.0.0
     */
    public val unit: Decoder<Unit> = Decoder { decoded(Unit) }

    /**
     * A status.
     *
     * @since 1.0.0
     */
    public val status: Decoder<String> = Decoder(::statusOf)

    /**
     * An integer.
     *
     * @since 1.0.0
     */
    public val integer: Decoder<Long> = Decoder(::integerOf)

    /**
     * A boolean, or the integers 1 and 0.
     *
     * @since 1.0.0
     */
    public val boolean: Decoder<Boolean> = Decoder(::booleanOf)

    /**
     * A bulk string.
     *
     * @since 1.0.0
     */
    public val bytes: Decoder<ByteString> = Decoder(::bytesOf)

    /**
     * A bulk string, a status or a verbatim string, as text decoded from UTF-8; malformed bytes become the
     * replacement character.
     *
     * @since 1.0.0
     */
    public val text: Decoder<String> = Decoder(::textOf)

    /**
     * A double, an integer or a bulk string that holds one, `inf`, `-inf` and `nan` included.
     *
     * @since 1.0.0
     */
    public val decimal: Decoder<Double> = Decoder(::decimalOf)

    /**
     * [decoder], or `null` for [Reply.Nil].
     *
     * @param T the type of a present value.
     * @param decoder the decoder of a present value.
     * @return the decoder.
     * @since 1.0.0
     */
    public fun <T> nullable(decoder: Decoder<T>): Decoder<T?> = Decoder { reply -> nullableOf(decoder, reply) }

    /**
     * An array or a set whose every element [element] decodes.
     *
     * @param T the type of an element.
     * @param element the decoder of an element.
     * @return the decoder.
     * @since 1.0.0
     */
    public fun <T> list(element: Decoder<T>): Decoder<List<T>> = Decoder { reply -> listFrom(element, reply) }

    /**
     * A map, or an array of alternating keys and values as RESP2 sends it, whose keys [key] and values [value]
     * decode; a key that comes twice keeps its last value.
     *
     * @param K the type of a key.
     * @param V the type of a value.
     * @param key the decoder of a key.
     * @param value the decoder of a value.
     * @return the decoder.
     * @since 1.0.0
     */
    public fun <K, V> map(key: Decoder<K>, value: Decoder<V>): Decoder<Map<K, V>> =
        Decoder { reply -> mapFrom(key, value, reply) }

    /**
     * [decoder], whose value [transform] turns into another.
     *
     * @param T the type the decoder decodes.
     * @param R the type of the transformed value.
     * @param decoder the decoder.
     * @param transform the transformation; it must not throw.
     * @return the decoder.
     * @since 1.0.0
     */
    public fun <T, R> mapped(decoder: Decoder<T>, transform: (T) -> R): Decoder<R> = Decoder { reply ->
        when (val result = decoder.decode(reply)) {
            is DecodeResult.Decoded -> decoded(transform(result.value))
            is DecodeResult.Rejected -> result
        }
    }

    /**
     * A decoded value.
     *
     * @param T the type of the value.
     * @param value the value.
     * @return the result.
     * @since 1.0.0
     */
    public fun <T> decoded(value: T): DecodeResult<T> = DecodeResult.Decoded(value)

    /**
     * A refusal that names what was expected and the shape of what came, never its content.
     *
     * @param expected what was expected, such as `an integer`.
     * @param reply what came.
     * @return the result.
     * @since 1.0.0
     */
    public fun rejected(expected: String, reply: Reply): DecodeResult<Nothing> =
        DecodeResult.Rejected("expected $expected but got ${ReplyDescriptions.describe(reply)}")

    /**
     * The elements of an array or the members of a set.
     *
     * @param reply the reply.
     * @return the items, or `null` for any other reply.
     * @since 1.0.0
     */
    public fun itemsOf(reply: Reply): List<Reply>? {
        if (reply is Reply.Members) return reply.items
        return (reply as? Reply.Elements)?.items
    }

    /**
     * The entries of a map, or of an array of alternating keys and values.
     *
     * @param reply the reply.
     * @return the entries, or `null` for any other reply and for an array of odd size.
     * @since 1.0.0
     */
    public fun entriesOf(reply: Reply): List<ReplyEntry>? {
        if (reply is Reply.Entries) return reply.items
        return flatEntriesOf(reply)
    }

    private fun <T> listFrom(element: Decoder<T>, reply: Reply): DecodeResult<List<T>> {
        val items = itemsOf(reply) ?: return rejected("an array", reply)
        return all(items, element)
    }

    private fun <K, V> mapFrom(key: Decoder<K>, value: Decoder<V>, reply: Reply): DecodeResult<Map<K, V>> {
        val entries = entriesOf(reply) ?: return rejected("a map", reply)
        return pairs(entries, key, value)
    }

    private fun flatEntriesOf(reply: Reply): List<ReplyEntry>? {
        val flat = (reply as? Reply.Elements)?.items
        val even = flat?.takeIf { elements -> elements.size % 2 == 0 }
        return even?.chunked(2) { pair -> ReplyEntry(key = pair[0], value = pair[1]) }
    }

    private fun <T> nullableOf(decoder: Decoder<T>, reply: Reply): DecodeResult<T?> {
        if (reply == Reply.Nil) return decoded(null)
        return decoder.decode(reply)
    }

    private fun <T> all(items: List<Reply>, element: Decoder<T>): DecodeResult<List<T>> {
        val values = ArrayList<T>(items.size)
        items.forEachIndexed { index, item ->
            when (val result = element.decode(item)) {
                is DecodeResult.Decoded -> values += result.value
                is DecodeResult.Rejected -> return DecodeResult.Rejected("[$index] ${result.reason}")
            }
        }
        return decoded(values)
    }

    private fun <K, V> pairs(entries: List<ReplyEntry>, key: Decoder<K>, value: Decoder<V>): DecodeResult<Map<K, V>> {
        val values = LinkedHashMap<K, V>(entries.size)
        entries.forEachIndexed { index, entry ->
            when (val pair = pairOf(index = index, entry = entry, key = key, value = value)) {
                is DecodeResult.Decoded -> values += pair.value
                is DecodeResult.Rejected -> return pair
            }
        }
        return decoded(values)
    }

    private fun <K, V> pairOf(
        index: Int,
        entry: ReplyEntry,
        key: Decoder<K>,
        value: Decoder<V>,
    ): DecodeResult<Pair<K, V>> = when (val decodedKey = key.decode(entry.key)) {
        is DecodeResult.Rejected -> DecodeResult.Rejected("key $index: ${decodedKey.reason}")
        is DecodeResult.Decoded -> paired(index, decodedKey.value, value.decode(entry.value))
    }

    private fun <K, V> paired(index: Int, key: K, value: DecodeResult<V>): DecodeResult<Pair<K, V>> = when (value) {
        is DecodeResult.Rejected -> DecodeResult.Rejected("value $index: ${value.reason}")
        is DecodeResult.Decoded -> decoded(key to value.value)
    }

    private fun okOf(reply: Reply): DecodeResult<Unit> {
        val status = reply as? Reply.Status
        return decoded(Unit).takeIf { status?.text == OK } ?: rejected("the status OK", reply)
    }

    private fun statusOf(reply: Reply): DecodeResult<String> {
        val status = reply as? Reply.Status ?: return rejected("a status", reply)
        return decoded(status.text)
    }

    private fun integerOf(reply: Reply): DecodeResult<Long> {
        val number = reply as? Reply.Integer ?: return rejected("an integer", reply)
        return decoded(number.value)
    }

    private fun bytesOf(reply: Reply): DecodeResult<ByteString> {
        val bulk = reply as? Reply.Bulk ?: return rejected("a bulk string", reply)
        return decoded(bulk.value)
    }

    private fun booleanOf(reply: Reply): DecodeResult<Boolean> {
        val isTrue = (reply as? Reply.Bool)?.isTrue ?: (reply as? Reply.Integer)?.let { number -> flags[number.value] }
        if (isTrue == null) return rejected("a boolean", reply)
        return decoded(isTrue)
    }

    private fun textOf(reply: Reply): DecodeResult<String> {
        val text = bulkText(reply) ?: (reply as? Reply.Status)?.text ?: (reply as? Reply.Verbatim)?.text
        if (text == null) return rejected("a text", reply)
        return decoded(text)
    }

    private fun decimalOf(reply: Reply): DecodeResult<Double> {
        val number = (reply as? Reply.Decimal)?.value
            ?: (reply as? Reply.Integer)?.run { value.toDouble() }
            ?: bulkText(reply)?.let(::parsedDecimal)
        if (number == null) return rejected("a double", reply)
        return decoded(number)
    }

    private fun bulkText(reply: Reply): String? {
        val bulk = reply as? Reply.Bulk
        return bulk?.run { value.decodeToString() }
    }

    private fun parsedDecimal(text: String): Double? = infinities[text.lowercase()] ?: text.toDoubleOrNull()
}
