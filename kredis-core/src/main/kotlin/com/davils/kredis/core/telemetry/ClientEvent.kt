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

package com.davils.kredis.core.telemetry

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kredis.core.failure.ClientFailure

private const val HASH_FACTOR: Int = 31

/**
 * What happened to a client, published on the bus of its telemetry under [TOPIC] while the topic has consumers. An
 * event names the client, the node and the connection, never a key, a value or a secret.
 *
 * @since 1.0.0
 */
public sealed interface ClientEvent : Event {
    /**
     * The name of the client.
     *
     * @since 1.0.0
     */
    public val client: String

    /**
     * A connection was opened and greeted.
     *
     * @property client the name of the client.
     * @property node the address of the server.
     * @property connection the number of the connection within the client.
     * @property isDowngraded whether the server did not speak RESP3 and the connection fell back to RESP2.
     * @since 1.0.0
     */
    public class Connected(
        override val client: String,
        public val node: String,
        public val connection: Long,
        public val isDowngraded: Boolean,
    ) : ClientEvent {
        override fun equals(other: Any?): Boolean = other is Connected &&
            other.client == client &&
            other.node == node &&
            other.connection == connection &&
            other.isDowngraded == isDowngraded

        override fun hashCode(): Int = listOf(client, node, connection, isDowngraded).hashCode()

        override fun toString(): String =
            "Connected(client=$client, node=$node, connection=$connection, isDowngraded=$isDowngraded)"
    }

    /**
     * A connection could not be opened.
     *
     * @property client the name of the client.
     * @property node the address of the server.
     * @property failure why.
     * @since 1.0.0
     */
    public class ConnectFailed(
        override val client: String,
        public val node: String,
        public val failure: ClientFailure,
    ) :
        ClientEvent {
        override fun equals(other: Any?): Boolean =
            other is ConnectFailed && other.client == client && other.node == node && other.failure == failure

        override fun hashCode(): Int = listOf(client, node, failure).hashCode()

        override fun toString(): String = "ConnectFailed(client=$client, node=$node, failure=$failure)"
    }

    /**
     * A connection broke; every call waiting on it failed.
     *
     * @property client the name of the client.
     * @property node the address of the server.
     * @property connection the number of the connection.
     * @property failure why.
     * @since 1.0.0
     */
    public class ConnectionLost(
        override val client: String,
        public val node: String,
        public val connection: Long,
        public val failure: ClientFailure,
    ) : ClientEvent {
        override fun equals(other: Any?): Boolean = other is ConnectionLost &&
            other.client == client &&
            other.node == node &&
            other.connection == connection &&
            other.failure == failure

        override fun hashCode(): Int = listOf(client, node, connection, failure).hashCode()

        override fun toString(): String =
            "ConnectionLost(client=$client, node=$node, connection=$connection, failure=$failure)"
    }

    /**
     * A reply arrived for a call that had been cancelled; the connection stayed in order.
     *
     * @property client the name of the client.
     * @property connection the number of the connection.
     * @since 1.0.0
     */
    public class ReplyOrphaned(override val client: String, public val connection: Long) : ClientEvent {
        override fun equals(other: Any?): Boolean =
            other is ReplyOrphaned && other.client == client && other.connection == connection

        override fun hashCode(): Int = client.hashCode() * HASH_FACTOR + connection.hashCode()

        override fun toString(): String = "ReplyOrphaned(client=$client, connection=$connection)"
    }

    /**
     * The running connections authenticated again with fresh credentials; a connection that could not is reported by
     * [ReauthenticationFailed] instead and not counted here.
     *
     * @property client the name of the client.
     * @property connections how many connections did.
     * @since 1.0.0
     */
    public class Reauthenticated(override val client: String, public val connections: Int) : ClientEvent {
        override fun equals(other: Any?): Boolean =
            other is Reauthenticated && other.client == client && other.connections == connections

        override fun hashCode(): Int = client.hashCode() * HASH_FACTOR + connections

        override fun toString(): String = "Reauthenticated(client=$client, connections=$connections)"
    }

    /**
     * A running connection could not authenticate again with fresh credentials, because the provider failed or the
     * server refused them. The connection keeps the identity it had, as Redis keeps it after a refused `AUTH`, and
     * stays in use unless the server closed it; it authenticates with the credentials of the provider when it is
     * opened again.
     *
     * @property client the name of the client.
     * @property node the address of the server.
     * @property connection the number of the connection.
     * @property failure why, such as `ClientFailure.Server` with `ErrorCode.WrongPassword`.
     * @since 1.0.0
     */
    public class ReauthenticationFailed(
        override val client: String,
        public val node: String,
        public val connection: Long,
        public val failure: ClientFailure,
    ) : ClientEvent {
        override fun equals(other: Any?): Boolean = other is ReauthenticationFailed &&
            other.client == client &&
            other.node == node &&
            other.connection == connection &&
            other.failure == failure

        override fun hashCode(): Int = listOf(client, node, connection, failure).hashCode()

        override fun toString(): String =
            "ReauthenticationFailed(client=$client, node=$node, connection=$connection, failure=$failure)"
    }

    /**
     * A replica started or stopped serving reads.
     *
     * @property client the name of the client.
     * @property node the address of the replica.
     * @property isServing whether it serves reads now.
     * @since 1.0.0
     */
    public class ReplicaChanged(override val client: String, public val node: String, public val isServing: Boolean) :
        ClientEvent {
        override fun equals(other: Any?): Boolean =
            other is ReplicaChanged && other.client == client && other.node == node && other.isServing == isServing

        override fun hashCode(): Int = listOf(client, node, isServing).hashCode()

        override fun toString(): String = "ReplicaChanged(client=$client, node=$node, isServing=$isServing)"
    }

    /**
     * The client was closed.
     *
     * @property client the name of the client.
     * @since 1.0.0
     */
    public class Closed(override val client: String) : ClientEvent {
        override fun equals(other: Any?): Boolean = other is Closed && other.client == client

        override fun hashCode(): Int = client.hashCode()

        override fun toString(): String = "Closed(client=$client)"
    }

    /**
     * The topic of the events of every client.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the events of every client are published under.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<ClientEvent> = TopicKey("kredis.client")
    }
}
