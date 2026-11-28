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

package com.davils.kredis.environment

import com.davils.knot.environment.Environment
import com.davils.konnect.core.port.Port
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.Protocol
import com.davils.krypt.core.SecretText

/**
 * Describes the server, the database, the credentials, the protocol and the client name of this client from the
 * `REDIS_*` variables of [environment] that [ClientSettings] names. It declares the endpoint, so the builder must not
 * declare it again; a `redis` URL switches TLS off, which the builder must then not declare either, while a `rediss`
 * URL or no URL leaves TLS to the builder, which hands it its krypt context. The password is kept as a `SecretText`;
 * the text Knot read it as is left to the garbage collector.
 *
 * @param environment the environment; the variables of the process by default.
 * @throws com.davils.kore.core.validation.report.ValidationException if a variable is malformed; the report names it
 *   and never its value.
 * @since 1.0.0
 */
public fun ClientBuilder.environment(environment: Environment = Environment.SYSTEM) {
    val settings = ClientSettings.load(environment)
    val url = settings[ClientSettings.url]?.let(Urls::parseOrNull)
    endpoint {
        (settings[ClientSettings.host] ?: url?.host)?.let { value -> host = value }
        (settings[ClientSettings.port] ?: url?.port)?.let { value -> port = Port(value) }
        (settings[ClientSettings.database] ?: url?.database)?.let { value -> database = value }
    }
    if (url != null && !url.isSecured) tls { isDisabled = true }
    val password = settings[ClientSettings.password]?.let(SecretText::of) ?: url?.password
    val username = settings[ClientSettings.username] ?: url?.username
    password?.let { secret -> credentials(username, secret) }
    settings[ClientSettings.protocol]?.let { version ->
        protocol = Protocol.entries.first { entry -> entry.version == version }
    }
    settings[ClientSettings.clientName]?.let { name -> connection { clientName = name } }
}
