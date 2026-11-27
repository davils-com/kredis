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
 * A member of a geo index with its position. Its `toString` shows neither.
 *
 * @property value the member.
 * @property position the position.
 * @since 1.0.0
 */
public class GeoMember(public val value: Value, public val position: GeoPosition) {
    override fun equals(other: Any?): Boolean = other is GeoMember && other.value == value && other.position == position

    override fun hashCode(): Int = value.hashCode() * HASH_FACTOR + position.hashCode()

    override fun toString(): String = "GeoMember($value)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
