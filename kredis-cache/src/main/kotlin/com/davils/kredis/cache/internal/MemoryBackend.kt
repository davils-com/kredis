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
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.environment
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cache.CacheConfiguration
import com.davils.kredis.cache.CacheFailure
import kotlinx.io.bytestring.ByteString
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import com.davils.kontinuity.cache.Cache as Store

internal class MemoryBackend(configuration: CacheConfiguration) : Backend {
    private val maxEntries = configuration.maxEntries

    private val entries: Store<String, MemoryEntry> = cache(
        name = "${configuration.name}.memory",
        environment = environmentOf(configuration),
    ) {
        maximumSize = maxEntries
        expireAfter { _, entry -> entry.lifetime }
    }

    private val index: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override val kind: String get() = KIND

    override suspend fun get(key: String): Outcome<ByteString?, CacheFailure> = Outcome.Success(entries[key]?.bytes)

    override suspend fun put(key: String, value: ByteString, lifetime: Duration): Outcome<Unit, CacheFailure> {
        entries.put(key, MemoryEntry(value, lifetime))
        index += key
        if (index.size > maxEntries * 2) index.removeIf { known -> known !in entries }
        return DONE
    }

    override suspend fun putAbsent(key: String, value: ByteString, lifetime: Duration): Outcome<Unit, CacheFailure> {
        if (entries[key] != null) return DONE
        return put(key, value, lifetime)
    }

    override suspend fun delete(key: String): Outcome<Unit, CacheFailure> {
        entries.remove(key)
        index -= key
        return DONE
    }

    override suspend fun deletePrefix(prefix: String): Outcome<Unit, CacheFailure> {
        val matching = index.filter { key -> key.startsWith(prefix) }
        matching.forEach { key -> delete(key) }
        return DONE
    }

    private fun environmentOf(configuration: CacheConfiguration): Environment = environment {
        timeSource = configuration.timeSource
    }

    private companion object {
        private const val KIND: String = "memory"
        private val DONE: Outcome<Unit, CacheFailure> = Outcome.Success(Unit)
    }
}
