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

package com.davils.kredis.cache

import com.davils.kredis.cache.internal.Names

/**
 * A tenant whose entries a cache keeps apart from every other tenant.
 *
 * @property name the name: 1 to [Limits.MAX_TENANT_LENGTH] letters, digits, dots, hyphens and underscores, not
 *   starting with a dot.
 * @since 1.0.0
 */
@JvmInline
public value class Tenant private constructor(public val name: String) {
    override fun toString(): String = "Tenant($name)"

    /**
     * Reading of tenants.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Reads [name] as a tenant.
         *
         * @param name the name.
         * @return the tenant, or `null` if [name] is no tenant.
         * @since 1.0.0
         */
        public fun parseOrNull(name: String): Tenant? = Tenant(name).takeIf { Names.isTenant(name) }

        /**
         * Reads [name] as a tenant, as [parseOrNull] does.
         *
         * @param name the name.
         * @return the tenant.
         * @throws IllegalArgumentException if [name] is no tenant; the message never repeats it.
         * @since 1.0.0
         */
        public fun parse(name: String): Tenant =
            requireNotNull(parseOrNull(name)) { "A tenant has 1 to 119 characters" }
    }
}
