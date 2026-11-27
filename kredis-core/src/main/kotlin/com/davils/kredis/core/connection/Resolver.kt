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

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kredis.core.endpoint.Host

/**
 * Resolves a host name into the addresses a connection tries, in order. Kredis calls it on the dispatcher of the
 * client for every new connection to a [Host.Named]; an IP address is never resolved. An application that must not
 * depend on the resolver of the operating system hands in its own.
 *
 * @since 1.0.0
 */
public fun interface Resolver {
    /**
     * The addresses of [host].
     *
     * @param host the host name.
     * @return the addresses, or an empty list if the name does not resolve.
     * @since 1.0.0
     */
    public suspend fun resolve(host: Host.Named): List<IpAddress>
}
