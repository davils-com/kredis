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

package com.davils.kredis.core

import com.davils.kredis.core.internal.transport.nio.NioTransportApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Builds a client. Nothing is connected yet; the first call, or [Client.connect], opens the connections.
 *
 * @param scope the scope the coroutines of the client run in, as children; cancelling it ends the client.
 * @param dispatcher the dispatcher every coroutine of the client runs on, the resolution of host names and the tasks of
 *   TLS included.
 * @param configure describes the client.
 * @return the client.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description has errors; every error is
 *   reported at once.
 * @since 1.0.0
 */
public fun redis(scope: CoroutineScope, dispatcher: CoroutineDispatcher, configure: ClientBuilder.() -> Unit): Client {
    val builder = ClientBuilder()
    builder.configure()
    return Client(
        configuration = builder.build(),
        transport = NioTransportApi(dispatcher),
        parent = scope,
        dispatcher = dispatcher,
    )
}
