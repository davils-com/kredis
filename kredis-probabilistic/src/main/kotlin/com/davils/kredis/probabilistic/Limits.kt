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

package com.davils.kredis.probabilistic

/**
 * The limits every input of the probabilistic commands is checked against before a command is built; nothing is
 * truncated silently.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most items, counts, values, ranks or sources one command carries.
     *
     * @since 1.0.0
     */
    public const val MAX_ITEMS: Int = 100_000

    /**
     * The largest number of items in a bucket of a cuckoo filter.
     *
     * @since 1.0.0
     */
    public const val MAX_BUCKET_SIZE: Long = 255

    /**
     * The most attempts of a cuckoo filter to swap items before it declares itself full.
     *
     * @since 1.0.0
     */
    public const val MAX_ITERATIONS: Long = 65_535

    /**
     * The largest growth factor of a cuckoo filter.
     *
     * @since 1.0.0
     */
    public const val MAX_CUCKOO_EXPANSION: Long = 32_768
}
