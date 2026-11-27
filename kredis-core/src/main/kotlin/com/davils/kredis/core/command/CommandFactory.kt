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

package com.davils.kredis.core.command

import com.davils.kredis.core.reply.Decoder

/**
 * Builds a command.
 *
 * @param R the type of the decoded reply.
 * @param name the name, such as `GET`.
 * @param decoder the decoder of the reply.
 * @param safety what running it twice does; [Safety.Unsafe] by default.
 * @param subcommand the subcommand, or `null`.
 * @param configure adds the arguments.
 * @return the command.
 * @since 1.0.0
 */
public fun <R> command(
    name: String,
    decoder: Decoder<R>,
    safety: Safety = Safety.Unsafe,
    subcommand: String? = null,
    configure: CommandBuilder.() -> Unit = {},
): Command<R> {
    val builder = CommandBuilder()
    builder.configure()
    return Command(
        name = name,
        subcommand = subcommand,
        arguments = builder.arguments,
        safety = safety,
        decoder = decoder,
    )
}
