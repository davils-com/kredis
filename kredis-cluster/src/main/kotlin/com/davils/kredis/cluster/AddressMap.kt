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

package com.davils.kredis.cluster

import com.davils.kredis.core.endpoint.ServerAddress

/**
 * Rewrites the addresses a cluster announces, in its topology and in its redirects, into the addresses the client
 * reaches them at, such as the ports Docker or a NAT maps them to. The map runs for every announced address; an
 * address it returns unchanged is not mapped. A redirect is followed only to a node of the known topology or to an
 * address the map rewrites, so a forged redirect cannot send a command anywhere else. A map that throws is contained:
 * the address counts as unmapped.
 *
 * @since 1.0.0
 */
public fun interface AddressMap {
    /**
     * Where the client reaches [address].
     *
     * @param address the address as the cluster announced it.
     * @return the address to connect to; [address] itself when it is not mapped.
     * @since 1.0.0
     */
    public fun map(address: ServerAddress): ServerAddress

    /**
     * The map that maps nothing.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Returns every address unchanged; the default.
         *
         * @since 1.0.0
         */
        public val Identity: AddressMap = AddressMap { address -> address }
    }
}
