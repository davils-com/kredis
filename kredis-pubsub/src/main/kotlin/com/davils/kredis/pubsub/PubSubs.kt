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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.pubsub

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.Client
import com.davils.kredis.pubsub.internal.ClientConnector
import kotlinx.coroutines.CoroutineScope

/**
 * Builds the Pub/Sub of [client]. Nothing is opened until the first flow is collected; the subscriber connection is
 * a dedicated connection of [client], so it shares its endpoint, TLS, credentials and limits, and closing [client]
 * closes the Pub/Sub.
 *
 * @param client the client; it must speak RESP3.
 * @param scope the scope the coroutine of the Pub/Sub runs in, on the dispatcher of [client].
 * @param configure configures the Pub/Sub.
 * @return the Pub/Sub, which the caller closes.
 * @throws com.davils.kore.core.validation.report.ValidationException if the configuration is invalid; its report
 *   names every problem.
 * @since 1.0.0
 */
public fun pubSub(client: Client, scope: CoroutineScope, configure: PubSubBuilder.() -> Unit = {}): PubSub {
    val builder = PubSubBuilder()
    builder.configure()
    return PubSub(
        configuration = builder.build(),
        connector = ClientConnector(client),
        parent = CoroutineScope(scope.coroutineContext + client.dispatcher),
        client = client.configuration.name,
    )
}
