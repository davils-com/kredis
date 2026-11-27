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

package com.davils.kredis.pubsub

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration and the subscriptions of a [PubSub] report.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The buffer of a subscriber is smaller than 1 or larger than [PubSubBuilder.MAX_BUFFER_CAPACITY].
     *
     * @since 1.0.0
     */
    public val INVALID_BUFFER_CAPACITY: ViolationCode = ViolationCode("kredis.pubsub.invalid-buffer-capacity")

    /**
     * The backoff of the reconnects never waits, so a server that refuses connections would be asked without pause.
     *
     * @since 1.0.0
     */
    public val INVALID_BACKOFF: ViolationCode = ViolationCode("kredis.pubsub.invalid-backoff")

    /**
     * A channel, a pattern or a shard channel is empty.
     *
     * @since 1.0.0
     */
    public val INVALID_CHANNEL: ViolationCode = ViolationCode("kredis.pubsub.invalid-channel")

    /**
     * A subscription names no topic or more than [PubSub.MAX_TOPICS].
     *
     * @since 1.0.0
     */
    public val INVALID_SUBSCRIPTION: ViolationCode = ViolationCode("kredis.pubsub.invalid-subscription")
}
