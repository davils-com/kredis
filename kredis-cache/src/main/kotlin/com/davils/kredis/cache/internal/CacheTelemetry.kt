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

package com.davils.kredis.cache.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.orThrow
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cache.CacheFailure
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
internal class CacheTelemetry(private val name: String, private val kind: String, registry: MeterRegistry?) {
    private val streak = AtomicInt(0)

    private val operations: Family<Counter>? = registry?.run {
        counter(OPERATIONS) {
            description = "The operations of a cache, by operation and outcome."
            labelKeys(CACHE, BACKEND, OPERATION, OUTCOME)
        }.orThrow()
    }

    private val lookups: Family<Counter>? = registry?.run {
        counter(LOOKUPS) {
            description = "The lookups of a cache, by whether they found a value."
            labelKeys(CACHE, RESULT)
        }.orThrow()
    }

    private val loads: Family<Counter>? = registry?.run {
        counter(LOADS) {
            description = "The values a cache loaded, or that a caller waited for while another loaded them."
            labelKeys(CACHE, OUTCOME)
        }.orThrow()
    }

    suspend fun <T> observed(
        operation: String,
        block: suspend () -> Outcome<T, CacheFailure>,
    ): Outcome<T, CacheFailure> {
        val result = block()
        val failure = (result as? Outcome.Failure)?.failure
        operations?.run { with(name, kind, operation, outcomeOf(failure)).increment() }
        if (failure is CacheFailure.Unavailable) streak.incrementAndFetch()
        if (failure !is CacheFailure.Unavailable) streak.store(0)
        return result
    }

    fun looked(isHit: Boolean) {
        lookups?.run { with(name, resultOf(isHit)).increment() }
    }

    fun landed(isLeader: Boolean) {
        loads?.run { with(name, leadOf(isLeader)).increment() }
    }

    fun health(): Health {
        val failures = streak.load()
        if (failures >= DOWN_STREAK) return Health.down(ReasonCode.ThresholdCrossed)
        return Health.degraded(ReasonCode.ThresholdCrossed).takeIf { failures >= DEGRADED_STREAK } ?: Health.Up
    }

    private fun outcomeOf(failure: CacheFailure?): String = when (failure) {
        null -> SUCCEEDED
        is CacheFailure.Unavailable -> UNAVAILABLE
        CacheFailure.Corrupt -> CORRUPT
        CacheFailure.Unencodable -> UNENCODABLE
        is CacheFailure.InvalidLifetime -> INVALID
    }

    private fun resultOf(isHit: Boolean): String {
        if (isHit) return HIT
        return MISS
    }

    private fun leadOf(isLeader: Boolean): String {
        if (isLeader) return LOADED
        return JOINED
    }

    companion object {
        const val OPERATIONS: String = "kredis.cache.operations"
        const val LOOKUPS: String = "kredis.cache.lookups"
        const val LOADS: String = "kredis.cache.loads"
        private const val CACHE: String = "cache"
        private const val BACKEND: String = "backend"
        private const val OPERATION: String = "operation"
        private const val OUTCOME: String = "outcome"
        private const val RESULT: String = "result"
        private const val SUCCEEDED: String = "succeeded"
        private const val UNAVAILABLE: String = "unavailable"
        private const val CORRUPT: String = "corrupt"
        private const val UNENCODABLE: String = "unencodable"
        private const val INVALID: String = "invalid"
        private const val HIT: String = "hit"
        private const val MISS: String = "miss"
        private const val LOADED: String = "loaded"
        private const val JOINED: String = "joined"
        private const val DEGRADED_STREAK: Int = 3
        private const val DOWN_STREAK: Int = 10
    }
}
