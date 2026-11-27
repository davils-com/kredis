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

import com.davils.knot.environment.schema.EnvironmentSchema
import com.davils.knot.environment.schema.Setting
import com.davils.kredis.core.Limits
import com.davils.kredis.core.Protocol

private const val MAX_PORT: Int = 65_535
private const val MAX_URL_LENGTH: Int = 2_048

/**
 * The variables a client reads, all under the prefix `REDIS_`. `REDIS_URL` holds the whole address, such as
 * `rediss://user:secret@cache.example.com:6380/2`; `REDIS_HOST`, `REDIS_PORT`, `REDIS_DATABASE`, `REDIS_USERNAME` and
 * `REDIS_PASSWORD` set the parts one by one and win over the URL. No variable names a file: TLS material comes from
 * the application, which hands the client its krypt context.
 *
 * @since 1.0.0
 */
public object ClientSettings : EnvironmentSchema(prefix = "REDIS_") {
    /**
     * `REDIS_URL`: the address as a `redis` URL, in plain text, or a `rediss` URL, over TLS.
     *
     * @since 1.0.0
     */
    public val url: Setting<String> = string("URL") {
        secret()
        description = "the address as a redis:// or rediss:// URL"
        accept("must be a redis or rediss URL") { text ->
            text.length <= MAX_URL_LENGTH && Urls.parseOrNull(text) != null
        }
    }

    /**
     * `REDIS_HOST`: the host name or IP address.
     *
     * @since 1.0.0
     */
    public val host: Setting<String> = string("HOST") {
        description = "the host name or IP address of the server"
        accept("must be a host name or an IP address") { text -> text.length <= Limits.MAX_HOST_LENGTH }
    }

    /**
     * `REDIS_PORT`: the port.
     *
     * @since 1.0.0
     */
    public val port: Setting<Int> = int("PORT") {
        description = "the port of the server"
        accept("must be a port") { value -> value in 1..MAX_PORT }
    }

    /**
     * `REDIS_DATABASE`: the database every connection selects.
     *
     * @since 1.0.0
     */
    public val database: Setting<Int> = int("DATABASE") {
        description = "the database every connection selects"
        accept("must be a database number") { value -> value in 0..Limits.MAX_DATABASE }
    }

    /**
     * `REDIS_USERNAME`: the ACL user.
     *
     * @since 1.0.0
     */
    public val username: Setting<String> = string("USERNAME") {
        description = "the ACL user"
    }

    /**
     * `REDIS_PASSWORD`: the password; masked in every report.
     *
     * @since 1.0.0
     */
    public val password: Setting<String> = string("PASSWORD") {
        secret()
        description = "the password of the ACL user"
    }

    /**
     * `REDIS_PROTOCOL`: `2` or `3`.
     *
     * @since 1.0.0
     */
    public val protocol: Setting<Int> = int("PROTOCOL") {
        description = "the protocol version, 2 or 3"
        accept("must be 2 or 3") { value -> Protocol.entries.any { entry -> entry.version == value } }
    }

    /**
     * `REDIS_CLIENT_NAME`: the name every connection announces.
     *
     * @since 1.0.0
     */
    public val clientName: Setting<String> = string("CLIENT_NAME") {
        description = "the name every connection announces"
    }
}
