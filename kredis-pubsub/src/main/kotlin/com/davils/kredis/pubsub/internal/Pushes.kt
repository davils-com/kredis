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

package com.davils.kredis.pubsub.internal

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.pubsub.Message
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

internal object Pushes {
    private const val PAIR: Int = 2
    private const val TRIPLE: Int = 3
    private const val THIRD: Int = 2

    private val shapes: Map<String, (List<ByteString>) -> Delivery?> = mapOf(
        TopicKind.Channel.message to ::published,
        TopicKind.Pattern.message to ::matched,
        TopicKind.Shard.message to ::sharded,
    )

    private val subscribing: Map<String, TopicKind> = TopicKind.entries.associateBy(TopicKind::subscribe)

    private val confirmations: Set<String> = TopicKind.entries.mapTo(HashSet()) { kind -> kind.subscribe.lowercase() }

    fun isConfirmation(push: Reply.Push): Boolean {
        val kind = push.elements.firstOrNull() as? Reply.Bulk
        return kind?.run { value.decodeToString() } in confirmations
    }

    fun refusal(push: Reply.Push): Refusal? {
        val error = push.elements.firstOrNull() as? Reply.Error ?: return null
        val words = push.elements.drop(1).mapNotNull { element -> (element as? Reply.Bulk)?.value }
        val name = words.firstOrNull()?.run { decodeToString().uppercase() }
        val kind = name?.let(subscribing::get)
        return kind?.let { found -> refusalOf(found, words.drop(1), error) }
    }

    private fun refusalOf(kind: TopicKind, names: List<ByteString>, error: Reply.Error): Refusal = Refusal(
        topics = names.mapTo(LinkedHashSet()) { name -> Topic(kind, name) },
        failure = ClientFailure.Server(code = error.code, detail = error.text),
    )

    fun delivery(push: Reply.Push): Delivery? {
        val parts = push.elements.map { element -> (element as? Reply.Bulk)?.value }
        val complete = parts.filterNotNull().takeIf { found -> found.size == parts.size } ?: return null
        val shape = complete.firstOrNull()?.let { kind -> shapes[kind.decodeToString()] }
        return shape?.invoke(complete.drop(1))
    }

    private fun published(parts: List<ByteString>): Delivery? {
        if (parts.size != PAIR) return null
        val message = Message.Published(Key(parts[0]), Value(parts[1]))
        return Delivery(Topic(TopicKind.Channel, parts[0]), message)
    }

    private fun sharded(parts: List<ByteString>): Delivery? {
        if (parts.size != PAIR) return null
        val message = Message.Sharded(Key(parts[0]), Value(parts[1]))
        return Delivery(Topic(TopicKind.Shard, parts[0]), message)
    }

    private fun matched(parts: List<ByteString>): Delivery? {
        if (parts.size != TRIPLE) return null
        val message = Message.Matched(
            pattern = parts[0].decodeToString(),
            channel = Key(parts[1]),
            payload = Value(parts[THIRD]),
        )
        return Delivery(Topic(TopicKind.Pattern, parts[0]), message)
    }
}
