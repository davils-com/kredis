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

package com.davils.kredis.core.connection

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.command.Command
import java.nio.channels.AsynchronousChannelGroup
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Decides how a client opens and uses its connections: how long opening one and a command may take, how many
 * connections its calls share, the options of the socket, the name it announces, the commands every connection sends
 * after its handshake and its heartbeat.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ConnectionBuilder internal constructor() : ValidatingBuilder<ConnectionConfiguration>() {
    override val subject: String get() = "connection"

    internal var heartbeat: Heartbeat = HeartbeatBuilder().build()

    internal val setups: MutableList<Command<*>> = mutableListOf()

    /**
     * How long opening a connection may take, the socket, TLS and the handshake together; ten seconds by default.
     *
     * @since 1.0.0
     */
    public var connectTimeout: Duration = DEFAULT_CONNECT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a command may wait for its reply; five seconds by default. A blocking command waits for its own
     * timeout on top.
     *
     * @since 1.0.0
     */
    public var commandTimeout: Duration = DEFAULT_COMMAND_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many connections the calls of the client share, from 1 to `Limits.MAX_MULTIPLEXING`; one by default. Every
     * connection carries many calls at once, in order, so a few connections serve many coroutines.
     *
     * @since 1.0.0
     */
    public var multiplexing: Int = 1
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a connection sends small writes at once instead of collecting them; on by default.
     *
     * @since 1.0.0
     */
    public var isTcpNoDelay: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the operating system probes quiet connections; on by default.
     *
     * @since 1.0.0
     */
    public var isKeepAlive: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name every connection announces through `CLIENT SETNAME`, or `null` to announce the name of the client, the
     * default; 1 to `Limits.MAX_CLIENT_NAME_LENGTH` printable ASCII characters without spaces.
     *
     * @since 1.0.0
     */
    public var clientName: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many push messages a connection keeps for a reader before it drops the oldest, from 1 to
     * `Limits.MAX_PUSH_CAPACITY`; 1024 by default. Every dropped push is counted.
     *
     * @since 1.0.0
     */
    public var pushCapacity: Int = DEFAULT_PUSH_CAPACITY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many bytes of push messages, as they arrived on the wire, a connection keeps for a reader before it drops
     * the oldest, from 1 to `Limits.MAX_PUSH_BUFFER_BYTES`; 64 MiB by default. A push larger than this is dropped
     * at once. Every dropped push is counted.
     *
     * @since 1.0.0
     */
    public var pushBufferBytes: Int = DEFAULT_PUSH_BUFFER_BYTES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The resolver of host names; the resolver of the operating system by default, called on the dispatcher of the
     * client.
     *
     * @since 1.0.0
     */
    public var resolver: Resolver? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The group of the asynchronous sockets, or `null` for the default group of the JDK, the default. The group runs
     * the completion of every read and write before Kredis resumes on the dispatcher of the client; an application
     * that wants these threads under its control hands in its own group and shuts it down after the client.
     *
     * @since 1.0.0
     */
    public var channelGroup: AsynchronousChannelGroup? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds [command] to the setup of the connections: every connection the client opens, shared, pooled, dedicated,
     * to a replica or again after it broke, sends the commands of its setup in the order they were added, after
     * `HELLO` or `AUTH`, `CLIENT SETNAME`, `CLIENT SETINFO`, `SELECT` and `CLIENT TRACKING`, before it serves a call,
     * such as `READONLY` for the replicas of a cluster. A command that fails, with an error of the server or a reply
     * its decoder rejects, fails opening the connection with that failure, and the connection is closed. The setup
     * holds at most `Limits.MAX_SETUP_COMMANDS` commands. The validation refuses with `INVALID_SETUP` every command
     * Kredis sends itself or that changes the state of a connection in a way Kredis cannot follow: `HELLO`, `AUTH`,
     * `SELECT`, `CLIENT SETNAME`, `CLIENT SETINFO`, `CLIENT TRACKING`, `CLIENT CACHING`, `CLIENT REPLY`, the
     * subscriptions of Pub/Sub, `MULTI`, `EXEC`, `DISCARD`, `WATCH`, `UNWATCH`, `MONITOR`, `RESET`, `ASKING` and
     * `QUIT`, and every command that blocks.
     *
     * @param command the command, which runs once on every new connection and should therefore be idempotent.
     * @since 1.0.0
     */
    public fun setup(command: Command<*>) {
        checkOpen()
        setups += command
    }

    /**
     * Configures the heartbeat.
     *
     * @param configure the heartbeat.
     * @since 1.0.0
     */
    public fun heartbeat(configure: HeartbeatBuilder.() -> Unit) {
        heartbeat = nested(HeartbeatBuilder(), ::heartbeat, configure) ?: return
    }

    override fun assemble(): ConnectionConfiguration = ConnectionConfiguration(this)

    /**
     * The defaults of the connections.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long opening a connection may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CONNECT_TIMEOUT: Duration = 10.seconds

        /**
         * How long a command may wait for its reply unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_COMMAND_TIMEOUT: Duration = 5.seconds

        /**
         * How many push messages a connection keeps unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PUSH_CAPACITY: Int = 1_024

        /**
         * How many bytes of push messages a connection keeps unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PUSH_BUFFER_BYTES: Int = 64 * 1_024 * 1_024
    }
}
