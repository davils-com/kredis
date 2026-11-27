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

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes an [AddressTable]: every entry maps the address a server announces to the address the client reaches it
 * at, written as `from("10.0.0.5", Port(6379)).to("localhost", Port(32768))`. An entry without a target, an invalid
 * host, the port 0 and an address mapped twice are reported at once, with `ViolationCodes.INVALID_ADDRESS_MAP`.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AddressMapBuilder @DavilsInternal constructor() : ValidatingBuilder<AddressTable>() {
    override val subject: String get() = "address map"

    internal val entries: MutableList<Entry> = mutableListOf()

    /**
     * Starts the entry of an announced address.
     *
     * @param host the host a server announces, a host name or an IP address.
     * @param port the port a server announces; [ServerAddress.DEFAULT_PORT] by default.
     * @return the entry, whose [Origin.to] names where the client connects to instead.
     * @since 1.0.0
     */
    public fun from(host: String, port: Port = ServerAddress.DEFAULT_PORT): Origin {
        checkOpen()
        entries += Entry(fromHost = host, fromPort = port)
        return Origin(this, entries.lastIndex)
    }

    override fun assemble(): AddressTable = AddressTable(this)

    internal fun target(index: Int, host: String, port: Port) {
        checkOpen()
        entries[index] = entries[index].copy(toHost = host, toPort = port)
    }

    /**
     * An announced address whose target is still to be named.
     *
     * @since 1.0.0
     */
    @DavilsDsl
    public class Origin internal constructor(private val builder: AddressMapBuilder, private val index: Int) {
        /**
         * Names where the client connects to instead of the announced address.
         *
         * @param host the host name or IP address the client connects to.
         * @param port the port the client connects to; [ServerAddress.DEFAULT_PORT] by default.
         * @since 1.0.0
         */
        public fun to(host: String, port: Port = ServerAddress.DEFAULT_PORT) {
            builder.target(index = index, host = host, port = port)
        }

        override fun toString(): String = "Origin"
    }

    internal data class Entry(
        val fromHost: String,
        val fromPort: Port,
        val toHost: String? = null,
        val toPort: Port = ServerAddress.DEFAULT_PORT,
    )
}
