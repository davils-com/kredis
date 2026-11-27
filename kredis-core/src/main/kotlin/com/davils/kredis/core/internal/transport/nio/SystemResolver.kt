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

package com.davils.kredis.core.internal.transport.nio

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kore.core.failure.contained
import com.davils.kredis.core.connection.Resolver
import com.davils.kredis.core.endpoint.Host
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.net.InetAddress

internal class SystemResolver(private val dispatcher: CoroutineDispatcher) : Resolver {
    override suspend fun resolve(host: Host.Named): List<IpAddress> = withContext(dispatcher) {
        val resolved = contained { InetAddress.getAllByName(host.value) }
        val addresses = resolved.getOrNull().orEmpty()
        addresses.mapNotNull { address -> address.hostAddress?.let(::literalOf) }
    }

    private fun literalOf(text: String): IpAddress? = IpAddress.parseOrNull(text.substringBefore(SCOPE))

    private companion object {
        private const val SCOPE: Char = '%'
    }
}
