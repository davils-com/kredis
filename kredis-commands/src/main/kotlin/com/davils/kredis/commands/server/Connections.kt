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

package com.davils.kredis.commands.server

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of the connection and its user: `CLIENT ID`, `CLIENT GETNAME`, `CLIENT LIST`, `ACL WHOAMI` and `ACL
 * USERS`. Every function only builds a command. The client refuses every `CLIENT` command on its shared connections,
 * whose identity is no single caller's, so run them inside an exclusive scope; `ACL` runs anywhere. The text of
 * `CLIENT LIST` names the addresses of other clients; never show it to someone who may not see them.
 *
 * @since 1.0.0
 */
public object Connections {
    private const val CLIENT: String = "CLIENT"
    private const val ACL: String = "ACL"

    /**
     * `CLIENT ID`: the id of the connection.
     *
     * @return the command, which decodes the id.
     * @since 1.0.0
     */
    public fun id(): Command<Long> = command(
        name = CLIENT,
        decoder = Decoders.integer,
        safety = Safety.ReadOnly,
        subcommand = "ID",
    )

    /**
     * `CLIENT GETNAME`: the name of the connection.
     *
     * @return the command, which decodes the name or `null` when it has none.
     * @since 1.0.0
     */
    public fun name(): Command<String?> = command(
        name = CLIENT,
        decoder = ValueDecoders.nullableText,
        safety = Safety.ReadOnly,
        subcommand = "GETNAME",
    )

    /**
     * `CLIENT LIST`: the connections of the server, one line each.
     *
     * @return the command, which decodes the text.
     * @since 1.0.0
     */
    public fun list(): Command<String> = command(
        name = CLIENT,
        decoder = Decoders.text,
        safety = Safety.ReadOnly,
        subcommand = "LIST",
    )

    /**
     * `ACL WHOAMI`: the user the connection is authenticated as.
     *
     * @return the command, which decodes the name of the user.
     * @since 1.0.0
     */
    public fun user(): Command<String> = command(
        name = ACL,
        decoder = Decoders.text,
        safety = Safety.ReadOnly,
        subcommand = "WHOAMI",
    )

    /**
     * `ACL USERS`: the names of every user of the server.
     *
     * @return the command, which decodes the names.
     * @since 1.0.0
     */
    public fun users(): Command<List<String>> = command(
        name = ACL,
        decoder = ValueDecoders.texts,
        safety = Safety.ReadOnly,
        subcommand = "USERS",
    )
}
