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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.ViolationCodes

/**
 * The server of a client, as [EndpointBuilder] describes it.
 *
 * @since 1.0.0
 */
public class Endpoint internal constructor(builder: EndpointBuilder) : Validatable {
    private val parsedHost: Host? = Host.parseOrNull(builder.host)

    private val host: Host? get() = parsedHost

    /**
     * The port.
     *
     * @since 1.0.0
     */
    public val port: Port = builder.port

    /**
     * The database every connection selects.
     *
     * @since 1.0.0
     */
    public val database: Int = builder.database

    /**
     * Where the server listens. Only an endpoint that passed its validation is ever handed out, so its host is valid.
     *
     * @since 1.0.0
     */
    public val address: ServerAddress
        get() = ServerAddress(parsedHost ?: Host.Named(INVALID), port)

    override fun ValidationScope.validate() {
        if (parsedHost == null) fail(::host, "must be a host name or an IP address", ViolationCodes.INVALID_HOST)
        if (port == Port.MIN) fail(::port, "must not be 0", ViolationCodes.INVALID_HOST)
        if (database in 0..Limits.MAX_DATABASE) return
        fail(::database, "must be between 0 and ${Limits.MAX_DATABASE}", ViolationCodes.INVALID_DATABASE)
    }

    override fun toString(): String = "$address/$database"

    private companion object {
        private const val INVALID: String = "invalid"
    }
}
