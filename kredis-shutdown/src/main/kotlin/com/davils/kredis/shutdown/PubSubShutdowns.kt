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
package com.davils.kredis.shutdown

import com.davils.knot.shutdown.ShutdownPlanBuilder
import com.davils.kredis.pubsub.PubSub

private const val DEFAULT_NAME: String = "redis-pubsub"

/**
 * Closes [pubSub] in the stop phase of the shutdown, so no message reaches the application while it stops; every flow
 * of the subscriptions completes. Closing a closed Pub/Sub does nothing. Needs `kredis-pubsub` on the class path.
 *
 * @param pubSub the Pub/Sub.
 * @param name the name of the task, `redis-pubsub` by default; it must be unique in the shutdown.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.redis(pubSub: PubSub, name: String = DEFAULT_NAME) {
    stop {
        task(name) { action { pubSub.close() } }
    }
}
