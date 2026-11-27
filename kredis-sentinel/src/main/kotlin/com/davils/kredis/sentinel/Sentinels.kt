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

package com.davils.kredis.sentinel

import com.davils.kredis.sentinel.internal.ClientConnector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Builds a client of a primary that Redis Sentinel monitors and starts looking the primary up in the background. The
 * client of every named sentinel is built at once, so a template of [SentinelBuilder.sentinelNode] that is invalid
 * fails here; one of [SentinelBuilder.node] fails with the first lookup.
 *
 * @param scope the scope the coroutines of the client and of the clients it builds run in, as children; cancelling it
 *   ends the client.
 * @param dispatcher the dispatcher every coroutine runs on.
 * @param configure describes the client.
 * @return the client, which the caller closes.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description has errors; every error of
 *   the description is reported at once.
 * @since 1.0.0
 */
public fun sentinel(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    configure: SentinelBuilder.() -> Unit,
): Sentinel {
    val builder = SentinelBuilder()
    builder.configure()
    val configuration = builder.build()
    return Sentinel(
        configuration = configuration,
        connector = ClientConnector(configuration = configuration, scope = scope, dispatcher = dispatcher),
        parent = scope,
        dispatcher = dispatcher,
    )
}
