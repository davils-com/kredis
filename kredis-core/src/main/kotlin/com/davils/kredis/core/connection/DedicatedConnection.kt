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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.execution.Replies
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.flow.Flow

/**
 * A connection of its own, outside the multiplexed connections and the pool of its client, for the modules of Kredis
 * that change the state of a connection, such as Pub/Sub. It is closed by its owner or with its client.
 *
 * @since 1.0.0
 */
@DavilsInternal
public class DedicatedConnection internal constructor(
    private val connection: Connection,
    private val diagnostics: Diagnostics,
) {
    /**
     * The push messages of the server, in order, until the connection closes; collect it once. The oldest are
     * dropped and counted when more than `ConnectionConfiguration.pushCapacity` of them or more than
     * `ConnectionConfiguration.pushBufferBytes` of their bytes wait for the collector.
     *
     * @since 1.0.0
     */
    public val pushes: Flow<Reply.Push> get() = connection.pushes

    /**
     * Whether the connection is open.
     *
     * @since 1.0.0
     */
    public val isOpen: Boolean get() = connection.isOpen

    /**
     * The protocol the connection speaks.
     *
     * @since 1.0.0
     */
    public val protocol: Protocol? get() = connection.protocol

    /**
     * Why the connection broke, or `null` while it is open.
     *
     * @since 1.0.0
     */
    public val failure: ClientFailure? get() = connection.failure

    /**
     * Writes [command] without waiting for a reply, for commands whose answers arrive as push messages. On a
     * subscriber connection a posted `SUBSCRIBE`, `PSUBSCRIBE`, `SSUBSCRIBE` or one of their `UNSUBSCRIBE` commands
     * waits in line for one confirmation per topic; when the server refuses it instead, with `NOPERM`, `CROSSSLOT` or
     * `MOVED` for example, the connection stays open and [pushes] carries a push whose first element is the
     * [Reply.Error] and whose other elements are the words of the refused command, its name and its topics.
     *
     * @param command the command.
     * @return whether it was written.
     * @since 1.0.0
     */
    public suspend fun post(command: Command<*>): Outcome<Unit, ClientFailure> = connection.post(
        listOf(Frame.of(command)),
    )

    /**
     * Runs [command] and decodes its reply.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    public suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> =
        Replies.single(connection, command, diagnostics)

    /**
     * Closes the connection.
     *
     * @since 1.0.0
     */
    public fun close() {
        connection.close()
    }

    override fun toString(): String = "DedicatedConnection(${connection.id}, isOpen=$isOpen)"
}
