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

package com.davils.kredis.core.command

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kredis.core.reply.Decoder
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

/**
 * A command of Redis as a value: its name, its arguments, what running it twice does and how its reply is decoded.
 * A command is immutable and can be sent any number of times; its `toString` names it without its arguments.
 *
 * @param R the type of the decoded reply.
 * @property name the name, such as `GET`.
 * @property subcommand the subcommand, such as `LIST` of `CLIENT LIST`, or `null`.
 * @param arguments the arguments, in order.
 * @property safety what running it twice does.
 * @property decoder the decoder of its reply.
 * @since 1.0.0
 */
public class Command<out R> internal constructor(
    public val name: String,
    public val subcommand: String?,
    arguments: List<Argument>,
    public val safety: Safety,
    public val decoder: Decoder<R>,
) {
    /**
     * The arguments, in order.
     *
     * @since 1.0.0
     */
    public val arguments: List<Argument> = arguments.immutableList()

    /**
     * The keys among the arguments, in order.
     *
     * @since 1.0.0
     */
    public val keys: List<Key>
        get() {
            val keyed = arguments.filterIsInstance<Argument.KeyArgument>()
            return keyed.map { argument -> argument.key }
        }

    /**
     * The name and the subcommand, such as `CLIENT LIST`.
     *
     * @since 1.0.0
     */
    public val label: String get() = listOfNotNull(name, subcommand).joinToString(SEPARATOR)

    /**
     * The words the command travels as: the name, the subcommand and every argument.
     *
     * @since 1.0.0
     */
    public val words: List<ByteString>
        get() {
            val head = listOfNotNull(name, subcommand).map(String::encodeToByteString)
            return head + arguments.map(Argument::bytes)
        }

    /**
     * The same command with another decoder.
     *
     * @param T the type of the new decoded reply.
     * @param decoder the decoder.
     * @return the command.
     * @since 1.0.0
     */
    public fun <T> decodedBy(decoder: Decoder<T>): Command<T> = Command(
        name = name,
        subcommand = subcommand,
        arguments = arguments,
        safety = safety,
        decoder = decoder,
    )

    override fun toString(): String = "Command($label, ${arguments.size} arguments, $safety)"

    private companion object {
        private const val SEPARATOR: String = " "
    }
}
