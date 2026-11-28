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

package com.davils.kredis.core.connection

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.internal.validation.clientName
import com.davils.kredis.core.internal.validation.positive
import com.davils.kredis.core.internal.validation.setup
import com.davils.kredis.core.internal.validation.within
import java.nio.channels.AsynchronousChannelGroup
import kotlin.time.Duration

/**
 * The connections of a client as [ConnectionBuilder] describes them.
 *
 * @since 1.0.0
 */
public class ConnectionConfiguration internal constructor(builder: ConnectionBuilder) : Validatable {
    /**
     * How long opening a connection may take.
     *
     * @since 1.0.0
     */
    public val connectTimeout: Duration = builder.connectTimeout

    /**
     * How long a command may wait for its reply.
     *
     * @since 1.0.0
     */
    public val commandTimeout: Duration = builder.commandTimeout

    /**
     * How many connections the calls of the client share.
     *
     * @since 1.0.0
     */
    public val multiplexing: Int = builder.multiplexing

    /**
     * Whether a connection sends small writes at once.
     *
     * @since 1.0.0
     */
    public val isTcpNoDelay: Boolean = builder.isTcpNoDelay

    /**
     * Whether the operating system probes quiet connections.
     *
     * @since 1.0.0
     */
    public val isKeepAlive: Boolean = builder.isKeepAlive

    /**
     * The name every connection announces, or `null` for the name of the client.
     *
     * @since 1.0.0
     */
    public val clientName: String? = builder.clientName

    /**
     * How many push messages a connection keeps for a reader.
     *
     * @since 1.0.0
     */
    public val pushCapacity: Int = builder.pushCapacity

    /**
     * How many bytes of push messages a connection keeps for a reader.
     *
     * @since 1.0.0
     */
    public val pushBufferBytes: Int = builder.pushBufferBytes

    /**
     * The resolver of host names, or `null` for the resolver of the operating system.
     *
     * @since 1.0.0
     */
    public val resolver: Resolver? = builder.resolver

    /**
     * The group of the asynchronous sockets, or `null` for the default group of the JDK.
     *
     * @since 1.0.0
     */
    public val channelGroup: AsynchronousChannelGroup? = builder.channelGroup

    /**
     * The heartbeat.
     *
     * @since 1.0.0
     */
    public val heartbeat: Heartbeat = builder.heartbeat

    /**
     * The commands every new connection sends after its handshake, in order.
     *
     * @since 1.0.0
     */
    public val setup: List<Command<*>> = builder.setups.immutableList()

    override fun ValidationScope.validate() {
        positive(::connectTimeout, connectTimeout)
        positive(::commandTimeout, commandTimeout)
        within(::multiplexing, multiplexing, 1..Limits.MAX_MULTIPLEXING)
        within(::pushCapacity, pushCapacity, 1..Limits.MAX_PUSH_CAPACITY)
        within(::pushBufferBytes, pushBufferBytes, 1..Limits.MAX_PUSH_BUFFER_BYTES)
        setup(::setup, setup)
        val name = clientName ?: return
        clientName(::clientName, name, Limits.MAX_CLIENT_NAME_LENGTH)
    }

    override fun toString(): String = "ConnectionConfiguration(connectTimeout=$connectTimeout, " +
        "commandTimeout=$commandTimeout, multiplexing=$multiplexing, setup=${setup.size}, heartbeat=$heartbeat)"
}
