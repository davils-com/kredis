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

package com.davils.kredis.sentinel

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress

/**
 * An [AddressMap] of fixed entries, as [AddressMapBuilder] describes it; an address without an entry is not mapped.
 *
 * @since 1.0.0
 */
public class AddressTable internal constructor(builder: AddressMapBuilder) : AddressMap, Validatable {
    private val declared: List<AddressMapBuilder.Entry> = builder.entries.toList()

    private val mappings: List<AddressMapBuilder.Entry> get() = declared

    /**
     * The entries, from the announced address to the address the client connects to.
     *
     * @since 1.0.0
     */
    public val entries: Map<ServerAddress, ServerAddress> = entriesOf(declared)

    override fun map(address: ServerAddress): ServerAddress = entries[address] ?: address

    override fun ValidationScope.validate() {
        each(::mappings, mappings) { entry ->
            if (addressOf(entry.fromHost, entry.fromPort) == null) {
                fail("must map $VALID_ADDRESS", ViolationCodes.INVALID_ADDRESS_MAP)
            }
            val target = entry.toHost?.let { host -> addressOf(host, entry.toPort) }
            if (target == null) {
                fail("must map to $VALID_ADDRESS", ViolationCodes.INVALID_ADDRESS_MAP)
            }
        }
        val origins = declared.mapNotNull { entry -> addressOf(entry.fromHost, entry.fromPort) }
        if (origins.distinct().size == origins.size) return
        fail(::mappings, "must not map an address twice", ViolationCodes.INVALID_ADDRESS_MAP)
    }

    override fun toString(): String = "AddressTable(${entries.size} entries)"

    private fun entriesOf(declared: List<AddressMapBuilder.Entry>): Map<ServerAddress, ServerAddress> {
        val pairs = declared.mapNotNull(::pairOf)
        return pairs.toMap().immutableMap()
    }

    private fun pairOf(entry: AddressMapBuilder.Entry): Pair<ServerAddress, ServerAddress>? {
        val origin = addressOf(entry.fromHost, entry.fromPort)
        val target = entry.toHost?.let { host -> addressOf(host, entry.toPort) }
        if (origin == null || target == null) return null
        return origin to target
    }

    private fun addressOf(host: String, port: Port): ServerAddress? {
        val parsed = Host.parseOrNull(host)?.takeIf { port != Port.MIN }
        return parsed?.let { found -> ServerAddress(found, port) }
    }

    private companion object {
        private const val VALID_ADDRESS: String = "a host name or an IP address with a port other than 0"
    }
}
