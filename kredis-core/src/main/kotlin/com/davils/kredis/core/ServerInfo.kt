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

package com.davils.kredis.core

/**
 * What the server told the first connection of a client about itself.
 *
 * @property version the version of Redis, or `unknown` when a RESP2 server did not say.
 * @property mode `standalone`, `cluster` or `sentinel`, or `unknown`.
 * @property role `master` or `replica`, or `unknown`.
 * @property protocol the protocol the connection speaks.
 * @since 1.0.0
 */
public class ServerInfo(
    public val version: String,
    public val mode: String,
    public val role: String,
    public val protocol: Protocol,
) {
    override fun equals(other: Any?): Boolean = other is ServerInfo &&
        other.version == version &&
        other.mode == mode &&
        other.role == role &&
        other.protocol == protocol

    override fun hashCode(): Int = listOf(version, mode, role, protocol).hashCode()

    override fun toString(): String = "ServerInfo(version=$version, mode=$mode, role=$role, protocol=$protocol)"

    /**
     * What a server that does not describe itself is described with.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The word for a property the server did not report.
         *
         * @since 1.0.0
         */
        public const val UNKNOWN: String = "unknown"
    }
}
