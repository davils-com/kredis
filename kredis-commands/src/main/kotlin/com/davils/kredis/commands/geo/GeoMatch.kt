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

import com.davils.kredis.core.command.Value

/**
 * A member `GEOSEARCH` found, with its distance from the origin and its position. Its `toString` shows only the
 * length of the member.
 *
 * @property value the member.
 * @property distance the distance from the origin, in the unit of the shape.
 * @property position the position.
 * @since 1.0.0
 */
public class GeoMatch(public val value: Value, public val distance: Double, public val position: GeoPosition) {
    override fun equals(other: Any?): Boolean =
        other is GeoMatch && other.value == value && other.distance.equals(distance) && other.position == position

    override fun hashCode(): Int = listOf(value, distance, position).hashCode()

    override fun toString(): String = "GeoMatch($value)"
}
