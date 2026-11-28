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

package com.davils.kredis.core.internal.pool

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.connection.ConnectionFactory
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.pool.HealthCheck
import com.davils.kredis.core.pool.PoolConfiguration
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class ConnectionPool(
    private val configuration: PoolConfiguration,
    private val factory: ConnectionFactory,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private val permits = Semaphore(configuration.maxSize)

    private val idle = ConcurrentLinkedDeque<PooledConnection>()

    private val lent: MutableSet<PooledConnection> = ConcurrentHashMap.newKeySet()

    private val total = AtomicInt(0)

    private val closed = AtomicBoolean(false)

    val inUse: Int get() = configuration.maxSize - permits.availablePermits

    val idleCount: Int get() = idle.size

    val size: Int get() = total.load()

    suspend fun borrow(): Outcome<PooledConnection, ClientFailure> {
        if (closed.load()) return Outcome.Failure(ClientFailure.Closed)
        val limit = configuration.borrowTimeout
        return withTimeoutOrNull(limit) { leased() } ?: Outcome.Failure(ClientFailure.Timeout(limit, Phase.Admission))
    }

    fun release(pooled: PooledConnection, isReusable: Boolean) {
        lent -= pooled
        val isKept = isReusable && !closed.load() && pooled.connection.isOpen
        if (isKept) {
            pooled.released.store(timeSource.markNow())
            idle.addFirst(pooled)
        }
        if (!isKept) discard(pooled)
        permits.release()
    }

    suspend fun maintain() {
        idle.removeIf(::isEvicted)
        while (!closed.load() && idle.size < configuration.minIdle && total.load() < configuration.maxSize) {
            val opened = opened() as? Outcome.Success ?: return
            idle.addFirst(opened.value)
        }
    }

    suspend fun <T> maintained(action: suspend (Connection) -> T): List<T> = coroutineScope {
        val claimed = idle.toList().mapNotNull(::claimed)
        val results = claimed.map { pooled -> async { returnedAfter(pooled, action) } }
        results.awaitAll()
    }

    fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        lent.forEach { pooled -> pooled.connection.close() }
        while (true) {
            val pooled = idle.pollFirst() ?: return
            discard(pooled)
        }
    }

    private suspend fun leased(): Outcome<PooledConnection, ClientFailure> {
        permits.acquire()
        return Permit(permits).use { permit ->
            val result = reused() ?: opened()
            if (result is Outcome.Success) lentOut(permit, result.value)
            result
        }
    }

    private fun lentOut(permit: Permit, pooled: PooledConnection) {
        permit.keep()
        lent += pooled
    }

    private fun claimed(pooled: PooledConnection): PooledConnection? {
        if (!permits.tryAcquire()) return null
        val isClaimed = pooled.connection.outstanding == 0 && idle.remove(pooled)
        if (!isClaimed) permits.release()
        return pooled.takeIf { isClaimed }
    }

    private suspend fun <T> returnedAfter(pooled: PooledConnection, action: suspend (Connection) -> T): T = try {
        action(pooled.connection)
    } finally {
        restored(pooled)
    }

    private fun restored(pooled: PooledConnection) {
        val isKept = !closed.load() && pooled.connection.isOpen
        if (isKept) idle.addLast(pooled)
        if (!isKept) discard(pooled)
        permits.release()
    }

    private fun isEvicted(pooled: PooledConnection): Boolean {
        if (isFresh(pooled)) return false
        discard(pooled)
        return true
    }

    private suspend fun reused(): Outcome<PooledConnection, ClientFailure>? {
        while (true) {
            val candidate = idle.pollFirst() ?: return null
            if (isLendable(candidate)) return Outcome.Success(candidate)
        }
    }

    private suspend fun isLendable(candidate: PooledConnection): Boolean {
        var isLendable = false
        try {
            isLendable = isFresh(candidate) && isHealthy(candidate)
        } finally {
            if (!isLendable) discard(candidate)
        }
        return isLendable
    }

    private suspend fun opened(): Outcome<PooledConnection, ClientFailure> {
        val opened = when (val result = factory.open()) {
            is Outcome.Success -> result.value
            is Outcome.Failure -> return result
        }
        total.incrementAndFetch()
        return Outcome.Success(PooledConnection(opened, timeSource.markNow()))
    }

    private fun isFresh(pooled: PooledConnection): Boolean = pooled.connection.isOpen &&
        pooled.created.elapsedNow() < configuration.maxAge &&
        pooled.released.load().elapsedNow() < configuration.maxIdle

    private suspend fun isHealthy(pooled: PooledConnection): Boolean {
        val idleFor = pooled.released.load().elapsedNow()
        val isChecked = when (configuration.healthCheck) {
            HealthCheck.Never -> false
            HealthCheck.WhenIdle -> idleFor >= configuration.healthCheckAfter
            HealthCheck.Always -> true
        }
        if (!isChecked) return true
        val answer = pooled.connection.single(PING) as? Outcome.Success
        return answer != null && answer.value !is Reply.Error
    }

    private fun discard(pooled: PooledConnection) {
        total.decrementAndFetch()
        pooled.connection.close()
    }

    private companion object {
        private val PING: Frame = Frame.of("PING")
    }
}
