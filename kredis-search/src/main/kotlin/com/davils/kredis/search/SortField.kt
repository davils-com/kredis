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

package com.davils.kredis.search

/**
 * A field to sort by and its direction.
 *
 * @property name the name of the field; it must be 1 to `Limits.MAX_FIELD_LENGTH` letters, digits and underscores.
 * @property isAscending whether the smallest value comes first.
 * @since 1.0.0
 */
public class SortField(public val name: String, public val isAscending: Boolean = true) {
    override fun equals(other: Any?): Boolean =
        other is SortField && other.name == name && other.isAscending == isAscending

    override fun hashCode(): Int = name.hashCode() * HASH_FACTOR + isAscending.hashCode()

    override fun toString(): String = "SortField(name=$name, isAscending=$isAscending)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
