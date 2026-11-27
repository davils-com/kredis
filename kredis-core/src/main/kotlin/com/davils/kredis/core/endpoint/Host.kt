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

package com.davils.kredis.core.endpoint

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.address.Ipv6Address
import com.davils.kredis.core.Limits

private const val MAX_LABEL_LENGTH: Int = 63
private const val LABEL_SEPARATOR: Char = '.'
private const val HYPHEN: Char = '-'
private const val UNDERSCORE: Char = '_'

/**
 * A host a client connects to: a host name or an IP address.
 *
 * @since 1.0.0
 */
public sealed interface Host {
    /**
     * The host as an address of the form `host:port` writes it; an IPv6 address is put in brackets.
     *
     * @since 1.0.0
     */
    public val authority: String

    /**
     * A host name, resolved through the `Resolver` of the client when a connection is opened.
     *
     * @property value the name in lower case: labels of letters, digits, hyphens and underscores, separated by dots.
     * @since 1.0.0
     */
    public class Named internal constructor(public val value: String) : Host {
        override val authority: String get() = value

        override fun equals(other: Any?): Boolean = other is Named && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = value
    }

    /**
     * An IP address of Konnect; it is never resolved.
     *
     * @property address the address.
     * @since 1.0.0
     */
    public class Literal(public val address: IpAddress) : Host {
        override val authority: String
            get() {
                if (address is Ipv6Address) return "[$address]"
                return address.toString()
            }

        override fun equals(other: Any?): Boolean = other is Literal && other.address == address

        override fun hashCode(): Int = address.hashCode()

        override fun toString(): String = address.toString()
    }

    /**
     * Reading of hosts.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Reads [text] as an IP address in the canonical forms of Konnect, or else as a host name of at most
         * [Limits.MAX_HOST_LENGTH] characters whose labels are one to 63 letters, digits, hyphens and underscores that
         * neither start nor end with a hyphen. A name is kept in lower case.
         *
         * @param text the text to read.
         * @return the host, or `null` if [text] is neither; nothing of it reaches a message.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): Host? {
            val address = IpAddress.parseOrNull(text)
            if (address != null) return Literal(address)
            val name = text.lowercase()
            return Named(name).takeIf { isHostName(name) }
        }

        /**
         * Reads [text] as a host, as [parseOrNull] does.
         *
         * @param text the text to read.
         * @return the host.
         * @throws IllegalArgumentException if [text] is neither an IP address nor a host name; the message never
         *   repeats it.
         * @since 1.0.0
         */
        public fun parse(text: String): Host =
            requireNotNull(parseOrNull(text)) { "A host is an IP address or a host name" }

        private fun isHostName(name: String): Boolean {
            if (name.isEmpty() || name.length > Limits.MAX_HOST_LENGTH) return false
            val labels = name.split(LABEL_SEPARATOR)
            return labels.all(::isLabel)
        }

        private fun isLabel(label: String): Boolean {
            if (label.isEmpty() || label.length > MAX_LABEL_LENGTH) return false
            val isBounded = label.first() != HYPHEN && label.last() != HYPHEN
            return isBounded && label.all(::isLabelCharacter)
        }

        private fun isLabelCharacter(character: Char): Boolean =
            character in 'a'..'z' || character in '0'..'9' || character == HYPHEN || character == UNDERSCORE
    }
}
