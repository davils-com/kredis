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
 * Where `GEOSEARCH` searches from.
 *
 * @since 1.0.0
 */
public sealed interface GeoOrigin {
    /**
     * From the position of a member of the index, as `FROMMEMBER` does.
     *
     * @property value the member.
     * @since 1.0.0
     */
    public class Member(public val value: Value) : GeoOrigin {
        override fun equals(other: Any?): Boolean = other is Member && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Member($value)"
    }

    /**
     * From a position, as `FROMLONLAT` does.
     *
     * @property position the position.
     * @since 1.0.0
     */
    public class Position(public val position: GeoPosition) : GeoOrigin {
        override fun equals(other: Any?): Boolean = other is Position && other.position == position

        override fun hashCode(): Int = position.hashCode()

        override fun toString(): String = "Position"
    }
}
