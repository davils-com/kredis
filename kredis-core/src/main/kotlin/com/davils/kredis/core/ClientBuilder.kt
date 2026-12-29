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

import com.davils.knot.failure.FailureHandler
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.connection.ConnectionBuilder
import com.davils.kredis.core.connection.ConnectionConfiguration
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.core.endpoint.Endpoint
import com.davils.kredis.core.endpoint.EndpointBuilder
import com.davils.kredis.core.pool.PoolBuilder
import com.davils.kredis.core.pool.PoolConfiguration
import com.davils.kredis.core.replica.ReplicasBuilder
import com.davils.kredis.core.replica.ReplicasConfiguration
import com.davils.kredis.core.reply.ReplyLimits
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import com.davils.kredis.core.resilience.ResilienceBuilder
import com.davils.kredis.core.resilience.ResilienceConfiguration
import com.davils.kredis.core.telemetry.TelemetryBuilder
import com.davils.kredis.core.telemetry.TelemetryConfiguration
import com.davils.kredis.core.tls.TlsBuilder
import com.davils.kredis.core.tls.TlsConfiguration
import com.davils.kredis.core.tracking.TrackingBuilder
import com.davils.kredis.core.tracking.TrackingConfiguration
import com.davils.krypt.core.SecretText
import kotlin.time.Duration

/**
 * Describes a client: its name, its server, TLS, credentials, connections, pool, resilience, limits, replicas, client
 * tracking, telemetry, logger and failure handler. Every problem of the description is reported at once when the client
 * is built.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ClientBuilder internal constructor() : ValidatingBuilder<ClientConfiguration>() {
    override val subject: String get() = "client"

    internal var endpoint: Endpoint = EndpointBuilder().build()

    internal var tls: TlsConfiguration? = null

    internal var connection: ConnectionConfiguration = ConnectionBuilder().build()

    internal var pool: PoolConfiguration = PoolBuilder().build()

    internal var resilience: ResilienceConfiguration = ResilienceBuilder().build()

    internal var telemetry: TelemetryConfiguration = TelemetryBuilder().build()

    internal var limits: ReplyLimits = ReplyLimitsBuilder().build()

    internal var replicas: ReplicasConfiguration = ReplicasBuilder().build()

    internal var tracking: TrackingConfiguration = TrackingBuilder().build()

    internal val setups: MutableList<Command<*>> = mutableListOf()

    /**
     * The name of the client in meters, spans and events and the name its connections announce; 1 to
     * `Limits.MAX_NAME_LENGTH` lower case letters, digits, dots and hyphens; `redis` by default.
     * Clients of one registry need names of their own: under the same name they share their series, and each overwrites
     * the gauge of the others.
     *
     * @since 1.0.0
     */
    public var name: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The protocol the connections ask for; [Protocol.Resp3] by default. A server that does not speak RESP3 is spoken
     * to in RESP2, which every connection reports.
     *
     * @since 1.0.0
     */
    public var protocol: Protocol = Protocol.Resp3
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The provider of the credentials, or `null` to connect without authenticating, the default.
     *
     * @since 1.0.0
     */
    public var credentials: CredentialsProvider? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether credentials may be sent over connections without TLS; off by default.
     *
     * @since 1.0.0
     */
    public var isPlaintextCredentialsAllowed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the running connections authenticate again with fresh credentials of the provider, or `null` never,
     * the default. Use it for credentials that expire, such as tokens of a provider of identities.
     *
     * @since 1.0.0
     */
    public var reauthentication: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The logger the client writes to, [Logger.None] by default, which writes nothing. The records go to its child
     * `kredis.client`: connections, replicas and reauthentication at `Info` and `Debug`, their failures at `Warn` and
     * unexpected failures of the background work at `Error`. A record names the client, the node, the connection and
     * the kind of the failure, never a key, a value, a payload or a secret, and needs no event bus. A logger must not
     * block; one that throws never breaks the client.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The failure handler of Knot that receives the unexpected failures of the background work of the client, or
     * `null` to only log them, the default. The eviction of the pool, the heartbeat, the probe of the replicas, the
     * reauthentication and the reader of a connection report from the origins `redis-client-eviction`,
     * `redis-client-heartbeat`, `redis-client-replicas`, `redis-client-reauthentication` and `redis-client-reader`.
     * An expected failure stays an `Outcome` and never goes there. The handler gets the exception as it was thrown,
     * whose message may hold what foreign code put into it. The client never closes the handler.
     *
     * @since 2.0.0
     */
    public var failures: FailureHandler? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Configures the server.
     *
     * @param configure the endpoint.
     * @since 1.0.0
     */
    public fun endpoint(configure: EndpointBuilder.() -> Unit) {
        endpoint = nested(EndpointBuilder(), ::endpoint, configure) ?: return
    }

    /**
     * Configures TLS, which is required unless it is switched off explicitly.
     *
     * @param configure the TLS.
     * @since 1.0.0
     */
    public fun tls(configure: TlsBuilder.() -> Unit) {
        tls = nested(TlsBuilder(), ::tls, configure) ?: return
    }

    /**
     * Configures the connections.
     *
     * @param configure the connections.
     * @since 1.0.0
     */
    public fun connection(configure: ConnectionBuilder.() -> Unit) {
        connection = nested(ConnectionBuilder(), ::connection, configure) ?: return
    }

    /**
     * Configures the pool of the transactions and exclusive scopes.
     *
     * @param configure the pool.
     * @since 1.0.0
     */
    public fun pool(configure: PoolBuilder.() -> Unit) {
        pool = nested(PoolBuilder(), ::pool, configure) ?: return
    }

    /**
     * Configures the resilience.
     *
     * @param configure the resilience.
     * @since 1.0.0
     */
    public fun resilience(configure: ResilienceBuilder.() -> Unit) {
        resilience = nested(ResilienceBuilder(), ::resilience, configure) ?: return
    }

    /**
     * Configures the telemetry.
     *
     * @param configure the telemetry.
     * @since 1.0.0
     */
    public fun telemetry(configure: TelemetryBuilder.() -> Unit) {
        telemetry = nested(TelemetryBuilder(), ::telemetry, configure) ?: return
    }

    /**
     * Configures the limits of the replies.
     *
     * @param configure the limits.
     * @since 1.0.0
     */
    public fun limits(configure: ReplyLimitsBuilder.() -> Unit) {
        limits = nested(ReplyLimitsBuilder(), ::limits, configure) ?: return
    }

    /**
     * Configures the replicas.
     *
     * @param configure the replicas.
     * @since 1.0.0
     */
    public fun replicas(configure: ReplicasBuilder.() -> Unit) {
        replicas = nested(ReplicasBuilder(), ::replicas, configure) ?: return
    }

    /**
     * Configures client tracking.
     *
     * @param configure the tracking.
     * @since 1.0.0
     */
    public fun tracking(configure: TrackingBuilder.() -> Unit) {
        tracking = nested(TrackingBuilder(), ::tracking, configure) ?: return
    }

    /**
     * Authenticates every connection with fixed credentials.
     *
     * @param username the ACL user, or `null` for the user `default`.
     * @param password the password.
     * @since 1.0.0
     */
    public fun credentials(username: String?, password: SecretText) {
        credentials = CredentialsProvider.of(Credentials(username, password))
    }

    /**
     * Adds [command] to the setup of every connection, after the commands of `connection { setup(...) }`, for the
     * modules of Kredis that build a client from a description a caller hands in, which may declare the connections
     * itself. The rules and the limit of `ConnectionBuilder.setup` apply to both lists together.
     *
     * @param command the command.
     * @since 1.0.0
     */
    @DavilsInternal
    public fun setup(command: Command<*>) {
        checkOpen()
        setups += command
    }

    override fun assemble(): ClientConfiguration = ClientConfiguration(this)

    /**
     * The defaults of a client.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of a client unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "redis"
    }
}
