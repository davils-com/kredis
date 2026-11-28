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

@file:OptIn(DavilsInternal::class, DavilsExperimental::class)

package com.davils.kredis.cache

import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.SingleFlight
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.cache.internal.Backend
import com.davils.kredis.cache.internal.CacheTelemetry
import com.davils.kredis.cache.internal.Generations
import com.davils.kredis.cache.internal.MemoryBackend
import com.davils.kredis.cache.internal.NearBackend
import com.davils.kredis.cache.internal.RedisBackend
import com.davils.kredis.core.Client
import kotlinx.coroutines.CoroutineScope

/**
 * A cache in Redis behind [client]. With the near cache switched on it keeps read entries in memory as well and
 * listens, in [scope], to the invalidations of client tracking, which the client must have switched on. Only the
 * connections to the primary are tracked, so the near cache reads every entry from the primary, even when the client
 * reads from replicas otherwise; a replica would never report that an entry changed. With `isNoLoop` the server
 * does not report the writes of the client itself, so the near cache forgets an entry before and after each of its
 * own writes and never keeps a value a read fetched while one of them was under way.
 *
 * @param client the client.
 * @param scope the scope the near cache listens in; cancelling it stops the near cache from hearing about changes,
 *   so it belongs to the lifetime of the client.
 * @param configure describes the cache.
 * @return the cache.
 * @throws ValidationException if the description has errors, or if the near cache is on and the client has no client
 *   tracking.
 * @since 1.0.0
 */
public fun cache(client: Client, scope: CoroutineScope, configure: CacheBuilder.() -> Unit = {}): Cache {
    val configuration = configurationOf(isTracked = client.configuration.tracking.isEnabled, configure = configure)
    val remote = RedisBackend(client)
    val isNear = configuration.nearCache.isEnabled
    val backend: Backend = remote.takeUnless { isNear }
        ?: NearBackend(
            remote = remote,
            configuration = configuration,
            invalidations = client.invalidations,
            scope = scope,
        )
    return cacheOf(configuration, backend)
}

/**
 * A cache in the memory of the process, bounded by `CacheBuilder.maxEntries`, which drops the least recently used
 * entries first. It shares nothing with other processes; use it in tests and for data that may differ per process.
 *
 * @param configure describes the cache.
 * @return the cache.
 * @throws ValidationException if the description has errors, the near cache included, which needs Redis.
 * @since 1.0.0
 */
public fun memoryCache(configure: CacheBuilder.() -> Unit = {}): Cache {
    val configuration = configurationOf(isTracked = false, configure = configure)
    return cacheOf(configuration, MemoryBackend(configuration))
}

private fun configurationOf(isTracked: Boolean, configure: CacheBuilder.() -> Unit): CacheConfiguration {
    val builder = CacheBuilder()
    builder.isTracked = isTracked
    builder.configure()
    return builder.build()
}

private fun cacheOf(configuration: CacheConfiguration, backend: Backend): Cache = Cache(
    backend = backend,
    telemetry = CacheTelemetry(name = configuration.name, kind = backend.kind, registry = configuration.meters),
    flights = SingleFlight(),
    generations = Generations(),
    name = configuration.name,
    tenant = null,
)
