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
 * A position on the earth. Redis accepts longitudes from -180 to 180 degrees and latitudes from about -85.05 to
 * 85.05 degrees and refuses any other; NaN is refused when the command is built.
 *
 * @property longitude the longitude in degrees.
 * @property latitude the latitude in degrees.
 * @since 1.0.0
 */
public class GeoPosition(public val longitude: Double, public val latitude: Double) {
    override fun equals(other: Any?): Boolean =
        other is GeoPosition && other.longitude.equals(longitude) && other.latitude.equals(latitude)

    override fun hashCode(): Int = longitude.hashCode() * HASH_FACTOR + latitude.hashCode()

    override fun toString(): String = "GeoPosition"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
