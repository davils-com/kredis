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

import kotlinx.io.bytestring.ByteString

/**
 * An argument of a command. Every argument travels as one bulk string, so no argument can become a second command.
 *
 * @since 1.0.0
 */
public sealed interface Argument {
    /**
     * The bytes of the argument.
     *
     * @since 1.0.0
     */
    public val bytes: ByteString

    /**
     * A key, which decides the hash slot of the command in a cluster and what client tracking reports.
     *
     * @property key the key.
     * @since 1.0.0
     */
    public class KeyArgument(public val key: Key) : Argument {
        override val bytes: ByteString get() = key.bytes

        override fun equals(other: Any?): Boolean = other is KeyArgument && other.key == key

        override fun hashCode(): Int = key.hashCode()

        override fun toString(): String = "KeyArgument($key)"
    }

    /**
     * Any other argument: a value, a token or a number.
     *
     * @property bytes the bytes.
     * @since 1.0.0
     */
    public class Plain(override val bytes: ByteString) : Argument {
        override fun equals(other: Any?): Boolean = other is Plain && other.bytes == bytes

        override fun hashCode(): Int = bytes.hashCode()

        override fun toString(): String = "Plain(${bytes.size} bytes)"
    }
}
