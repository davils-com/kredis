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

package com.davils.kredis.core.codec

/**
 * The text of numbers as Redis reads and writes them.
 *
 * @since 1.0.0
 */
public object Numbers {
    private const val POSITIVE_INFINITY: String = "+inf"
    private const val NEGATIVE_INFINITY: String = "-inf"

    private val texts: Map<Double, String> = mapOf(
        Double.POSITIVE_INFINITY to POSITIVE_INFINITY,
        Double.NEGATIVE_INFINITY to NEGATIVE_INFINITY,
    )

    private val infinities: Map<String, Double> = mapOf(
        "inf" to Double.POSITIVE_INFINITY,
        POSITIVE_INFINITY to Double.POSITIVE_INFINITY,
        NEGATIVE_INFINITY to Double.NEGATIVE_INFINITY,
    )

    /**
     * The text of [value] as Redis reads a double: `+inf` and `-inf` for the infinities and the shortest decimal
     * that reads back as [value] otherwise.
     *
     * @param value the value; NaN is not a number Redis accepts.
     * @return the text.
     * @throws IllegalArgumentException if [value] is NaN.
     * @since 1.0.0
     */
    public fun text(value: Double): String {
        require(!value.isNaN()) { "Redis accepts no NaN" }
        return texts[value] ?: value.toString()
    }

    /**
     * Reads a double as Redis writes it.
     *
     * @param text the text.
     * @return the value, or `null` if [text] holds none.
     * @since 1.0.0
     */
    public fun parse(text: String): Double? =
        infinities[text.lowercase()] ?: text.toDoubleOrNull()?.takeUnless { value ->
            value.isNaN()
        }
}
