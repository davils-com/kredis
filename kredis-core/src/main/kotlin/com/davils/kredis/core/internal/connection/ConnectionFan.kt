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

package com.davils.kredis.core.internal.connection

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.onSuccess
import com.davils.kredis.core.failure.ClientFailure
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement

@OptIn(ExperimentalAtomicApi::class)
internal class ConnectionFan(
    size: Int,
    private val factory: ConnectionFactory,
    private val isTracked: Boolean,
    private val onOpened: (Connection) -> Unit = {},
) {
    private val slots: List<FanSlot> = List(size) { FanSlot() }

    private val cursor = AtomicInt(0)

    val node: String get() = factory.node

    val connections: List<Connection> get() = slots.mapNotNull { slot -> slot.connection.load() }

    val isOpen: Boolean get() = connections.any(Connection::isOpen)

    suspend fun next(): Outcome<Connection, ClientFailure> {
        val index = (cursor.fetchAndIncrement() and Int.MAX_VALUE) % slots.size
        return of(slots[index])
    }

    suspend fun all(): List<Outcome<Connection, ClientFailure>> = slots.map { slot -> of(slot) }

    fun close() {
        slots.forEach { slot -> slot.connection.exchange(null)?.close() }
    }

    private suspend fun of(slot: FanSlot): Outcome<Connection, ClientFailure> {
        val current = slot.connection.load()
        if (current != null && current.isOpen) return Outcome.Success(current)
        return slot.lock.withLock { reopened(slot) }
    }

    private suspend fun reopened(slot: FanSlot): Outcome<Connection, ClientFailure> {
        val current = slot.connection.load()
        if (current != null && current.isOpen) return Outcome.Success(current)
        return factory.open(isTracked).onSuccess { opened ->
            slot.connection.store(opened)
            onOpened(opened)
        }
    }
}
