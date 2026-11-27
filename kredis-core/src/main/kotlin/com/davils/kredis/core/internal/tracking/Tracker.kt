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

package com.davils.kredis.core.internal.tracking

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.tracking.Invalidation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.io.bytestring.decodeToString
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class Tracker(private val scope: CoroutineScope) {
    private val flow = MutableSharedFlow<Invalidation>(extraBufferCapacity = BUFFER)

    private val lossy = AtomicBoolean(false)

    val invalidations: SharedFlow<Invalidation> = flow.asSharedFlow()

    fun follow(connection: Connection) {
        scope.launch {
            for (push in connection.pushes) delivered(push)
            flow.emit(Invalidation.Everything)
        }
    }

    fun dropped() {
        lossy.store(true)
    }

    private suspend fun delivered(push: Reply.Push) {
        if (lossy.exchange(false)) flow.emit(Invalidation.Everything)
        val invalidation = invalidationOf(push) ?: return
        flow.emit(invalidation)
    }

    private fun invalidationOf(push: Reply.Push): Invalidation? {
        val kind = (push.elements.firstOrNull() as? Reply.Bulk)?.run { value.decodeToString() }
        if (kind != INVALIDATE) return null
        val keys = push.elements.getOrNull(1)?.let(::keysOf)
        return keys?.let(Invalidation::Changed) ?: Invalidation.Everything
    }

    private fun keysOf(payload: Reply): List<Key>? {
        val items = Decoders.itemsOf(payload) ?: return null
        return items.mapNotNull { item -> (item as? Reply.Bulk)?.run { Key(value) } }
    }

    private companion object {
        private const val INVALIDATE: String = "invalidate"
        private const val BUFFER: Int = 1_024
    }
}
