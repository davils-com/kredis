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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.failure.ClientFailure

private const val HASH_FACTOR: Int = 31
private const val NONE: String = "none"

/**
 * What happened to a [PubSub], published on the bus of its configuration under [TOPIC] while the topic has consumers.
 * An event names the client and counts topics, never a channel, a pattern or a payload; single messages are counted
 * by the meters, not reported as events.
 *
 * @since 1.0.0
 */
public sealed interface PubSubEvent : Event {
    /**
     * The name of the client.
     *
     * @since 1.0.0
     */
    public val client: String

    /**
     * The subscriber connection was opened and every topic was subscribed on it.
     *
     * @property client the name of the client.
     * @property topics how many topics were subscribed.
     * @property isResubscribed whether a connection before it broke, so messages may have been lost in between.
     * @since 1.0.0
     */
    public class Subscribed(override val client: String, public val topics: Int, public val isResubscribed: Boolean) :
        PubSubEvent {
        override fun equals(other: Any?): Boolean = other is Subscribed &&
            other.client == client &&
            other.topics == topics &&
            other.isResubscribed == isResubscribed

        override fun hashCode(): Int = listOf(client, topics, isResubscribed).hashCode()

        override fun toString(): String = "Subscribed(client=$client, topics=$topics, isResubscribed=$isResubscribed)"
    }

    /**
     * The subscriber connection could not be opened; it is tried again after a backoff.
     *
     * @property client the name of the client.
     * @property failure why.
     * @since 1.0.0
     */
    public class ConnectFailed(override val client: String, public val failure: ClientFailure) : PubSubEvent {
        override fun equals(other: Any?): Boolean =
            other is ConnectFailed && other.client == client && other.failure == failure

        override fun hashCode(): Int = client.hashCode() * HASH_FACTOR + failure.hashCode()

        override fun toString(): String = "ConnectFailed(client=$client, failure=$failure)"
    }

    /**
     * The subscriber connection broke; it is opened again after a backoff.
     *
     * @property client the name of the client.
     * @property failure why, or `null` when the connection ended without a failure.
     * @since 1.0.0
     */
    public class ConnectionLost(override val client: String, public val failure: ClientFailure?) : PubSubEvent {
        override fun equals(other: Any?): Boolean =
            other is ConnectionLost && other.client == client && other.failure == failure

        override fun hashCode(): Int = client.hashCode() * HASH_FACTOR + failure.hashCode()

        override fun toString(): String = "ConnectionLost(client=$client, failure=${failure ?: NONE})"
    }

    /**
     * The subscriber connection speaks another protocol than RESP3, so the Pub/Sub cannot serve.
     *
     * @property client the name of the client.
     * @property protocol the protocol the connection speaks, or `null` when it did not say.
     * @since 1.0.0
     */
    public class Unsupported(override val client: String, public val protocol: Protocol?) : PubSubEvent {
        override fun equals(other: Any?): Boolean =
            other is Unsupported && other.client == client && other.protocol == protocol

        override fun hashCode(): Int = client.hashCode() * HASH_FACTOR + protocol.hashCode()

        override fun toString(): String = "Unsupported(client=$client, protocol=${protocol ?: NONE})"
    }

    /**
     * The Pub/Sub was closed.
     *
     * @property client the name of the client.
     * @since 1.0.0
     */
    public class Closed(override val client: String) : PubSubEvent {
        override fun equals(other: Any?): Boolean = other is Closed && other.client == client

        override fun hashCode(): Int = client.hashCode()

        override fun toString(): String = "Closed(client=$client)"
    }

    /**
     * The topic of the events of every Pub/Sub.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the events of every Pub/Sub are published under.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<PubSubEvent> = TopicKey("kredis.pubsub")
    }
}
