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

import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import com.davils.kredis.patterns.fixture.Scripted
import com.davils.kredis.patterns.internal.QueueScripts
import com.davils.kredis.patterns.queue.Queue
import com.davils.kredis.patterns.queue.QueueBuilder

class QueueServer {
    val scripted: Scripted = Scripted()

    val groups: ArrayDeque<Reply> = ArrayDeque()

    val pendings: ArrayDeque<Reply> = ArrayDeque()

    val claims: ArrayDeque<Reply> = ArrayDeque()

    val reads: ArrayDeque<Reply> = ArrayDeque()

    var buried: Reply = Reply.Integer(1)

    suspend fun installed(): QueueServer {
        scripted.on("XGROUP") { groups.removeFirstOrNull() ?: FakeCommands.OK }
        scripted.on("XPENDING") { pendings.removeFirstOrNull() ?: EMPTY }
        scripted.on("XCLAIM") { claims.removeFirstOrNull() ?: EMPTY }
        scripted.on("XREADGROUP") { reads.removeFirstOrNull() ?: Reply.Nil }
        scripted.on(QueueScripts.bury) { buried }
        scripted.on(QueueScripts.acknowledge) { Reply.Integer(1) }
        return this
    }

    fun <V> queue(codec: Codec<V>, configure: QueueBuilder.() -> Unit = {}): Queue<V> {
        val builder = QueueBuilder()
        builder.name = NAME
        builder.consumer = CONSUMER
        builder.configure()
        return Queue(configuration = builder.build(), commands = scripted.commands, codec = codec)
    }

    fun texts(configure: QueueBuilder.() -> Unit = {}): Queue<String> = queue(Codecs.utf8, configure)

    companion object {
        const val NAME: String = "jobs"
        const val CONSUMER: String = "worker-1"

        private val EMPTY: Reply = Reply.Elements(emptyList())
    }
}
