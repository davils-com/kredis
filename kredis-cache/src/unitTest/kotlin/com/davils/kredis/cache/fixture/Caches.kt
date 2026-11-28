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

package com.davils.kredis.cache.fixture

import com.davils.kollect.core.MeterRegistry
import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.concurrency.SingleFlight
import com.davils.kredis.cache.Cache
import com.davils.kredis.cache.Namespace
import com.davils.kredis.cache.internal.Backend
import com.davils.kredis.cache.internal.CacheTelemetry
import com.davils.kredis.cache.internal.Generations
import com.davils.kredis.serialization.Serialized

internal val PROFILES: Namespace<Profile> = Namespace.of("profiles", Serialized.json<Profile>())

@OptIn(DavilsExperimental::class)
internal fun cacheOf(backend: Backend, name: String = "test", registry: MeterRegistry? = null): Cache = Cache(
    backend = backend,
    telemetry = CacheTelemetry(name = name, kind = backend.kind, registry = registry),
    flights = SingleFlight(),
    generations = Generations(),
    name = name,
    tenant = null,
)
