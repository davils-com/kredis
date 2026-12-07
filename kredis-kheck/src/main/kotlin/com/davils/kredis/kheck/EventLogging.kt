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

package com.davils.kredis.kheck

import com.davils.kore.kheck.Logger
import com.davils.konfetti.core.EventBus
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.pubsub.PubSubEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Writes every event of the clients and the Pub/Subs that publish on [bus] to [logger], until [scope] is cancelled or
 * the returned job is.
 *
 * @param bus the bus the telemetry of the clients publishes on.
 * @param logger the logger.
 * @param scope the scope the two consumers run in.
 * @return the job of the consumers.
 * @throws IllegalStateException if the bus refuses to declare the topics, for example because it is closed.
 * @since 1.0.0
 */
public fun logEvents(bus: EventBus, logger: Logger, scope: CoroutineScope): Job {
    val clients = bus.declare(ClientEvent.TOPIC).getOrThrow()
    val pubSubs = bus.declare(PubSubEvent.TOPIC).getOrThrow()
    return scope.launch {
        launch { clients.events().collect { envelope -> EventLogs.log(envelope.payload, logger) } }
        launch { pubSubs.events().collect { envelope -> EventLogs.log(envelope.payload, logger) } }
    }
}
