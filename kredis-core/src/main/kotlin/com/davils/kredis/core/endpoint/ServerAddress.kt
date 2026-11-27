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

/**
 * Where a server listens: a host and a port.
 *
 * @property host the host.
 * @property port the port.
 * @since 1.0.0
 */
public class ServerAddress(public val host: Host, public val port: Port = DEFAULT_PORT) {
    override fun equals(other: Any?): Boolean = other is ServerAddress && other.host == host && other.port == port

    override fun hashCode(): Int = host.hashCode() * HASH_FACTOR + port.hashCode()

    override fun toString(): String = "${host.authority}:${port.value}"

    /**
     * The port Redis listens on by default.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val HASH_FACTOR: Int = 31

        /**
         * The port Redis listens on by default, 6379.
         *
         * @since 1.0.0
         */
        public val DEFAULT_PORT: Port = Port(6379)
    }
}
