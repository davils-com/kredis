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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure

private const val HASH_FACTOR: Int = 31

/**
 * What happened to a [Sentinel], published on the bus of its configuration under [TOPIC] while the topic has
 * consumers. An event names the client and addresses, never the name of the primary, a key, a value or the text of a
 * server message.
 *
 * @since 1.0.0
 */
public sealed interface SentinelEvent : Event {
    /**
     * The name of the client.
     *
     * @since 1.0.0
     */
    public val sentinel: String

    /**
     * The client follows a primary that a sentinel named and that confirmed its role.
     *
     * @property sentinel the name of the client.
     * @property primary the address of the primary, after the address map.
     * @property replicas how many replicas serve reads.
     * @since 1.0.0
     */
    public class Followed(override val sentinel: String, public val primary: ServerAddress, public val replicas: Int) :
        SentinelEvent {
        override fun equals(other: Any?): Boolean =
            other is Followed && other.sentinel == sentinel && other.primary == primary && other.replicas == replicas

        override fun hashCode(): Int = listOf(sentinel, primary, replicas).hashCode()

        override fun toString(): String = "Followed(sentinel=$sentinel, primary=$primary, replicas=$replicas)"
    }

    /**
     * No sentinel named a primary that confirmed its role; the client keeps the primary it followed, if any.
     *
     * @property sentinel the name of the client.
     * @property failure the failure of the last attempt.
     * @since 1.0.0
     */
    public class Unresolved(override val sentinel: String, public val failure: ClientFailure) : SentinelEvent {
        override fun equals(other: Any?): Boolean =
            other is Unresolved && other.sentinel == sentinel && other.failure == failure

        override fun hashCode(): Int = sentinel.hashCode() * HASH_FACTOR + failure.hashCode()

        override fun toString(): String = "Unresolved(sentinel=$sentinel, failure=$failure)"
    }

    /**
     * A sentinel announced a failover of the primary with `+switch-master`, so the primary is looked up again.
     *
     * @property sentinel the name of the client.
     * @since 1.0.0
     */
    public class Switched(override val sentinel: String) : SentinelEvent {
        override fun equals(other: Any?): Boolean = other is Switched && other.sentinel == sentinel

        override fun hashCode(): Int = sentinel.hashCode()

        override fun toString(): String = "Switched(sentinel=$sentinel)"
    }

    /**
     * A sentinel refused the subscription to `+switch-master`, such as for a user whose ACL denies the channel, so
     * the client learns of a failover of that sentinel only through its periodic lookup and the next failed call.
     *
     * @property sentinel the name of the client.
     * @property address the address of the sentinel that refused.
     * @property failure why the sentinel refused.
     * @since 1.0.0
     */
    public class SwitchesRefused(
        override val sentinel: String,
        public val address: ServerAddress,
        public val failure: ClientFailure,
    ) : SentinelEvent {
        private val identity: List<Any> get() = listOf(sentinel, address, failure)

        override fun equals(other: Any?): Boolean = other is SwitchesRefused && other.identity == identity

        override fun hashCode(): Int = identity.hashCode()

        override fun toString(): String = "SwitchesRefused(sentinel=$sentinel, address=$address, failure=$failure)"
    }

    /**
     * The client was closed.
     *
     * @property sentinel the name of the client.
     * @since 1.0.0
     */
    public class Closed(override val sentinel: String) : SentinelEvent {
        override fun equals(other: Any?): Boolean = other is Closed && other.sentinel == sentinel

        override fun hashCode(): Int = sentinel.hashCode()

        override fun toString(): String = "Closed(sentinel=$sentinel)"
    }

    /**
     * The topic of the events of every client of Sentinel.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the events of every client of Sentinel are published under.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<SentinelEvent> = TopicKey("kredis.sentinel")
    }
}
