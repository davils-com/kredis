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

/**
 * Rewrites the addresses a server announces, such as the nodes of a cluster in its topology and its redirects or the
 * primary, the replicas and the sentinels a sentinel names, into the addresses the client reaches them at, such as
 * the ports Docker or a NAT maps them to. The map runs for every announced address; an address it returns unchanged
 * is not mapped. The modules that use a map contain one that throws: the address then counts as unmapped. A map may
 * be called from many coroutines at once and must be safe for that.
 *
 * @since 1.0.0
 */
public fun interface AddressMap {
    /**
     * Where the client reaches [address].
     *
     * @param address the address as the server announced it.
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
