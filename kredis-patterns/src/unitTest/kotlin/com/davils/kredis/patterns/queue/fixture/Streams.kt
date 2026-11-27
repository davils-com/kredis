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

package com.davils.kredis.patterns.queue.fixture

import com.davils.kredis.commands.stream.StreamId
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.patterns.fixture.bulk
import com.davils.kredis.patterns.queue.Delivery
import com.davils.kredis.patterns.queue.Queue
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

const val STREAM: String = "kredis:queue:{jobs}"
const val DEAD: String = "kredis:queue:{jobs}:dead"
const val PAYLOAD: String = "payload"
const val GROUP: String = "workers"

private const val IDLE: Long = 60_000

fun entry(id: String, fields: List<String>): Reply = Reply.Elements(
    listOf(bulk(id), Reply.Elements(fields.map(::bulk))),
)

fun payload(entry: Pair<String, String>): Reply = entry(entry.first, listOf(PAYLOAD, entry.second))

fun read(entries: List<Reply>): Reply = Reply.Elements(
    listOf(Reply.Elements(listOf(bulk(STREAM), Reply.Elements(entries)))),
)

fun pending(id: String, deliveries: Long): Reply =
    Reply.Elements(listOf(bulk(id), bulk(QueueServer.CONSUMER), Reply.Integer(IDLE), Reply.Integer(deliveries)))

fun <V> delivered(entry: Pair<String, V>, attempt: Long = 1): Delivery<V> =
    Delivery(StreamId(entry.first), entry.second, attempt)

suspend fun <V> Queue<V>.taken(count: Int): List<Delivery<V>> {
    val deliveries = consume()
    return deliveries.take(count).toList()
}
