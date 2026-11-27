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

package com.davils.kredis.commands.geo

/**
 * The area `GEOSEARCH` searches in, around its origin. Its sizes must be positive; NaN is refused when the command
 * is built.
 *
 * @since 1.0.0
 */
public sealed interface GeoShape {
    /**
     * The unit of the sizes and of the distances the search answers.
     *
     * @since 1.0.0
     */
    public val unit: GeoUnit

    /**
     * A circle, as `BYRADIUS` searches.
     *
     * @property radius the radius.
     * @property unit the unit of the radius.
     * @since 1.0.0
     */
    public class Radius(public val radius: Double, override val unit: GeoUnit) : GeoShape {
        override fun equals(other: Any?): Boolean = other is Radius && other.radius.equals(radius) && other.unit == unit

        override fun hashCode(): Int = radius.hashCode() * HASH_FACTOR + unit.hashCode()

        override fun toString(): String = "Radius($radius $unit)"
    }

    /**
     * A rectangle aligned to the meridians, as `BYBOX` searches.
     *
     * @property width the width.
     * @property height the height.
     * @property unit the unit of the width and the height.
     * @since 1.0.0
     */
    public class Box(public val width: Double, public val height: Double, override val unit: GeoUnit) : GeoShape {
        override fun equals(other: Any?): Boolean =
            other is Box && other.width.equals(width) && other.height.equals(height) && other.unit == unit

        override fun hashCode(): Int = listOf(width, height, unit).hashCode()

        override fun toString(): String = "Box($width x $height $unit)"
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
