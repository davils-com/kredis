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
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Names the server of a client: its host, its port and the database every connection selects.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class EndpointBuilder internal constructor() : ValidatingBuilder<Endpoint>() {
    override val subject: String get() = "endpoint"

    /**
     * The host, a host name or an IP address; `localhost` by default.
     *
     * @since 1.0.0
     */
    public var host: String = DEFAULT_HOST
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The port; [ServerAddress.DEFAULT_PORT] by default.
     *
     * @since 1.0.0
     */
    public var port: Port = ServerAddress.DEFAULT_PORT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The database every connection selects, from 0 to `Limits.MAX_DATABASE`; 0 by default. A cluster has only the
     * database 0.
     *
     * @since 1.0.0
     */
    public var database: Int = 0
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): Endpoint = Endpoint(this)

    /**
     * The defaults of an endpoint.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The host unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_HOST: String = "localhost"
    }
}
