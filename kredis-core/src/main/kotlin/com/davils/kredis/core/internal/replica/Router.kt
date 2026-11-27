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

package com.davils.kredis.core.internal.replica

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.connection.ConnectionFan
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import kotlinx.io.bytestring.decodeToString
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement

@OptIn(ExperimentalAtomicApi::class)
internal class Router(
    private val primary: ConnectionFan,
    val replicas: List<Replica>,
    private val readFrom: ReadFrom,
    private val onChanged: (String, Boolean) -> Unit,
) {
    private val cursor = AtomicInt(0)

    val isShort: Boolean get() = replicas.any { replica -> !replica.serving.load() }

    suspend fun connection(safety: Safety): Outcome<Connection, ClientFailure> {
        val isPrimary = safety != Safety.ReadOnly || readFrom == ReadFrom.Primary
        val replica = servingReplica().takeUnless { isPrimary }
        if (isPrimary || replica == null) return primaryOr(isPrimary)
        return opened(replica)
    }

    private suspend fun opened(replica: Replica): Outcome<Connection, ClientFailure> {
        val opened = replica.fan.next()
        if (opened is Outcome.Success) return opened
        changed(replica, isServing = false)
        return fallback()
    }

    private suspend fun primaryOr(isPrimary: Boolean): Outcome<Connection, ClientFailure> {
        if (isPrimary) return primary.next()
        return fallback()
    }

    suspend fun probe() {
        replicas.forEach { replica -> changed(replica, isServing = isLinked(replica)) }
    }

    private fun servingReplica(): Replica? {
        val serving = replicas.filter { replica -> replica.serving.load() }
        if (serving.isEmpty()) return null
        val index = (cursor.fetchAndIncrement() and Int.MAX_VALUE) % serving.size
        return serving[index]
    }

    private suspend fun fallback(): Outcome<Connection, ClientFailure> {
        if (readFrom == ReadFrom.PreferReplica) return primary.next()
        return Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NoReplica))
    }

    private suspend fun isLinked(replica: Replica): Boolean {
        val connection = replica.fan.next() as? Outcome.Success ?: return false
        val reply = connection.value.single(ROLE) as? Outcome.Success
        val items = reply?.let { found -> Decoders.itemsOf(found.value) }.orEmpty()
        val role = items.firstOrNull()?.let(::textOf)
        val state = items.getOrNull(STATE_INDEX)?.let(::textOf)
        return role == REPLICA_ROLE && state == CONNECTED
    }

    private fun changed(replica: Replica, isServing: Boolean) {
        if (replica.serving.exchange(isServing) == isServing) return
        onChanged(replica.node, isServing)
    }

    private fun textOf(reply: Reply): String? = (reply as? Reply.Bulk)?.run { value.decodeToString() }

    private companion object {
        private const val STATE_INDEX: Int = 3
        private const val REPLICA_ROLE: String = "slave"
        private const val CONNECTED: String = "connected"
        private val ROLE: Frame = Frame.of("ROLE")
    }
}
