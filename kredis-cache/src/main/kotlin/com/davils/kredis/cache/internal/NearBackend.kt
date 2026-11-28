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

import com.davils.kontinuity.cache.cache
import com.davils.kontinuity.core.environment
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.onSuccess
import com.davils.kredis.cache.CacheConfiguration
import com.davils.kredis.cache.CacheFailure
import com.davils.kredis.core.tracking.Invalidation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration
import com.davils.kontinuity.cache.Cache as Store

@OptIn(ExperimentalAtomicApi::class)
internal class NearBackend(
    private val remote: RedisBackend,
    configuration: CacheConfiguration,
    invalidations: Flow<Invalidation>,
    scope: CoroutineScope,
) : Backend {
    private val near: Store<String, ByteString> = cache(
        name = "${configuration.name}.near",
        environment = environment { timeSource = configuration.timeSource },
    ) {
        maximumSize = configuration.nearCache.maxEntries
        expireAfterWrite = configuration.nearCache.lifetime
    }

    private val epoch = AtomicLong(0L)

    override val kind: String get() = KIND

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { invalidations.collect(::forget) }
    }

    override suspend fun get(key: String): Outcome<ByteString?, CacheFailure> {
        val cached = near[key]
        if (cached != null) return Outcome.Success(cached)
        val seen = epoch.load()
        return remote.getFromPrimary(key).onSuccess { bytes -> remember(key, bytes, seen) }
    }

    override suspend fun put(key: String, value: ByteString, lifetime: Duration): Outcome<Unit, CacheFailure> =
        changed(key) { remote.put(key, value, lifetime) }

    override suspend fun putAbsent(key: String, value: ByteString, lifetime: Duration): Outcome<Unit, CacheFailure> =
        changed(key) { remote.putAbsent(key, value, lifetime) }

    override suspend fun delete(key: String): Outcome<Unit, CacheFailure> = changed(key) { remote.delete(key) }

    override suspend fun deletePrefix(prefix: String): Outcome<Unit, CacheFailure> {
        forgetEverything()
        try {
            return remote.deletePrefix(prefix)
        } finally {
            forgetEverything()
        }
    }

    private inline fun changed(key: String, write: () -> Outcome<Unit, CacheFailure>): Outcome<Unit, CacheFailure> {
        forget(key)
        try {
            return write()
        } finally {
            forget(key)
        }
    }

    private fun forget(key: String) {
        epoch.incrementAndFetch()
        near.remove(key)
    }

    private fun forgetEverything() {
        epoch.incrementAndFetch()
        near.clear()
    }

    private fun remember(key: String, bytes: ByteString?, seen: Long) {
        val isCurrent = epoch.load() == seen
        if (bytes == null || !isCurrent) return
        near.put(key, bytes)
        if (epoch.load() != seen) near.remove(key)
    }

    private fun forget(invalidation: Invalidation) {
        epoch.incrementAndFetch()
        when (invalidation) {
            Invalidation.Everything -> near.clear()
            is Invalidation.Changed -> invalidation.keys.forEach { key -> near.remove(entryOf(key.bytes)) }
        }
    }

    private fun entryOf(bytes: ByteString): String = bytes.decodeToString().removePrefix(RedisBackend.PREFIX)

    private companion object {
        private const val KIND: String = "redis+near"
    }
}
