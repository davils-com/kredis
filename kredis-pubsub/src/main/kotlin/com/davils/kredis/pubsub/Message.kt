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

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value

private const val HASH_FACTOR: Int = 31

/**
 * A message of Pub/Sub as the server pushed it. Channel, pattern and payload come from the server as they are and may
 * come from anyone who may publish; a message is immutable, and its `toString` shows only their sizes.
 *
 * @since 1.0.0
 */
public sealed interface Message {
    /**
     * The channel the message was published to.
     *
     * @since 1.0.0
     */
    public val channel: Key

    /**
     * The payload.
     *
     * @since 1.0.0
     */
    public val payload: Value

    /**
     * A message of a channel that was subscribed by its name.
     *
     * @property channel the channel.
     * @property payload the payload.
     * @since 1.0.0
     */
    public class Published(override val channel: Key, override val payload: Value) : Message {
        override fun equals(other: Any?): Boolean =
            other is Published && other.channel == channel && other.payload == payload

        override fun hashCode(): Int = channel.hashCode() * HASH_FACTOR + payload.hashCode()

        override fun toString(): String = "Published(channel=$channel, payload=$payload)"
    }

    /**
     * A message of a channel that matched a subscribed pattern.
     *
     * @property pattern the pattern the channel matched, as it was subscribed.
     * @property channel the channel.
     * @property payload the payload.
     * @since 1.0.0
     */
    public class Matched(public val pattern: String, override val channel: Key, override val payload: Value) :
        Message {
        override fun equals(other: Any?): Boolean =
            other is Matched && other.pattern == pattern && other.channel == channel && other.payload == payload

        override fun hashCode(): Int = listOf(pattern, channel, payload).hashCode()

        override fun toString(): String =
            "Matched(pattern=${pattern.length} characters, channel=$channel, payload=$payload)"
    }

    /**
     * A message of a shard channel.
     *
     * @property channel the shard channel.
     * @property payload the payload.
     * @since 1.0.0
     */
    public class Sharded(override val channel: Key, override val payload: Value) : Message {
        override fun equals(other: Any?): Boolean =
            other is Sharded && other.channel == channel && other.payload == payload

        override fun hashCode(): Int = channel.hashCode() * HASH_FACTOR + payload.hashCode()

        override fun toString(): String = "Sharded(channel=$channel, payload=$payload)"
    }
}
