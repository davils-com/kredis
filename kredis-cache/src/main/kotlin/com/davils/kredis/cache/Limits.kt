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

/**
 * The hard limits of the shared cache.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The longest name of a cache or a namespace, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_NAME_LENGTH: Int = 63

    /**
     * The longest identifier of a key within its namespace, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_ID_LENGTH: Int = 512

    /**
     * The longest name of a tenant, in characters.
     *
     * @since 1.0.0
     */
    public const val MAX_TENANT_LENGTH: Int = 119

    /**
     * The most entries of a near cache or of a cache in memory.
     *
     * @since 1.0.0
     */
    public const val MAX_ENTRIES: Int = 10_000_000
}
