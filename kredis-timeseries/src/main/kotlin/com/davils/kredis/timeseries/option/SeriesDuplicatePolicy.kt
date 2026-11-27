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

package com.davils.kredis.timeseries.option

/**
 * What a series does with a sample whose timestamp it already holds.
 *
 * @since 1.0.0
 */
public enum class SeriesDuplicatePolicy(internal val token: String) {
    /**
     * Refuse the new sample.
     *
     * @since 1.0.0
     */
    Block("BLOCK"),

    /**
     * Keep the old value.
     *
     * @since 1.0.0
     */
    First("FIRST"),

    /**
     * Keep the new value.
     *
     * @since 1.0.0
     */
    Last("LAST"),

    /**
     * Keep the smaller value.
     *
     * @since 1.0.0
     */
    Min("MIN"),

    /**
     * Keep the larger value.
     *
     * @since 1.0.0
     */
    Max("MAX"),

    /**
     * Keep the sum of both values.
     *
     * @since 1.0.0
     */
    Sum("SUM"),
}
