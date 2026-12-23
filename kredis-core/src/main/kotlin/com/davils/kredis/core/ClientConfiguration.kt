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

package com.davils.kredis.core

import com.davils.knot.failure.FailureHandler
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.connection.ConnectionConfiguration
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.core.endpoint.Endpoint
import com.davils.kredis.core.internal.validation.identifier
import com.davils.kredis.core.internal.validation.positive
import com.davils.kredis.core.internal.validation.setup
import com.davils.kredis.core.pool.PoolConfiguration
import com.davils.kredis.core.replica.ReplicasConfiguration
import com.davils.kredis.core.reply.ReplyLimits
import com.davils.kredis.core.resilience.ResilienceConfiguration
import com.davils.kredis.core.telemetry.TelemetryConfiguration
import com.davils.kredis.core.tls.TlsBuilder
import com.davils.kredis.core.tls.TlsConfiguration
import com.davils.kredis.core.tracking.TrackingConfiguration
import kotlin.time.Duration

/**
 * A client as [ClientBuilder] describes it.
 *
 * @since 1.0.0
 */
public class ClientConfiguration internal constructor(builder: ClientBuilder) : Validatable {
    private val declaredTls: TlsConfiguration? = builder.tls

    /**
     * The name of the client.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * The protocol the connections ask for.
     *
     * @since 1.0.0
     */
    public val protocol: Protocol = builder.protocol

    /**
     * The provider of the credentials, or `null`.
     *
     * @since 1.0.0
     */
    public val credentials: CredentialsProvider? = builder.credentials

    /**
     * Whether credentials may be sent without TLS.
     *
     * @since 1.0.0
     */
    public val isPlaintextCredentialsAllowed: Boolean = builder.isPlaintextCredentialsAllowed

    /**
     * How often the running connections authenticate again, or `null`.
     *
     * @since 1.0.0
     */
    public val reauthentication: Duration? = builder.reauthentication

    /**
     * The server.
     *
     * @since 1.0.0
     */
    public val endpoint: Endpoint = builder.endpoint

    /**
     * The TLS; a configuration without a context and with TLS on when none was declared, which the validation refuses.
     *
     * @since 1.0.0
     */
    public val tls: TlsConfiguration = declaredTls ?: TlsConfiguration(TlsBuilder())

    /**
     * The connections.
     *
     * @since 1.0.0
     */
    public val connection: ConnectionConfiguration = builder.connection

    /**
     * The pool.
     *
     * @since 1.0.0
     */
    public val pool: PoolConfiguration = builder.pool

    /**
     * The resilience.
     *
     * @since 1.0.0
     */
    public val resilience: ResilienceConfiguration = builder.resilience

    /**
     * The telemetry.
     *
     * @since 1.0.0
     */
    public val telemetry: TelemetryConfiguration = builder.telemetry

    /**
     * The limits of the replies.
     *
     * @since 1.0.0
     */
    public val limits: ReplyLimits = builder.limits

    /**
     * The replicas.
     *
     * @since 1.0.0
     */
    public val replicas: ReplicasConfiguration = builder.replicas

    /**
     * The client tracking.
     *
     * @since 1.0.0
     */
    public val tracking: TrackingConfiguration = builder.tracking

    /**
     * The logger the client writes to.
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    /**
     * The handler of the unexpected failures of the background work, or `null`.
     *
     * @since 2.0.0
     */
    public val failures: FailureHandler? = builder.failures

    private val setup: List<Command<*>> = builder.setups.immutableList()

    internal val setupCommands: List<Command<*>> = connection.setup + setup

    override fun ValidationScope.validate() {
        identifier(::name, name, Limits.MAX_NAME_LENGTH)
        if (declaredTls == null) {
            fail(::tls, "is required unless it is switched off explicitly", ViolationCodes.TLS_REQUIRED)
        }
        reauthentication?.let { interval -> positive(::reauthentication, interval) }
        if (setup.isNotEmpty()) setup(property = ::setup, commands = setup, total = setupCommands.size)
        if (tracking.isEnabled && protocol != Protocol.Resp3) {
            fail(::tracking, "needs the protocol RESP3", ViolationCodes.PROTOCOL_REQUIRED)
        }
        if (endpoint.address in replicas.addresses) {
            fail(::replicas, "must not name the primary", ViolationCodes.DUPLICATE_ADDRESS)
        }
        val isExposed = credentials != null && tls.isDisabled
        if (!isExposed || isPlaintextCredentialsAllowed) return
        fail(::credentials, "must not be sent without TLS", ViolationCodes.PLAINTEXT_CREDENTIALS)
    }

    override fun toString(): String = "ClientConfiguration(name=$name, endpoint=$endpoint, tls=${tls.isEnabled}, " +
        "protocol=$protocol, credentials=${credentials != null}, replicas=${replicas.addresses.size})"
}
