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

package com.davils.kredis.commands.sortedset

import com.davils.kredis.core.command.Value

/**
 * A bound of a lexicographic range of members, which only orders members of equal scores. Its `toString` never
 * shows the member.
 *
 * @since 1.0.0
 */
public sealed interface LexBound {
    /**
     * The bound includes [value].
     *
     * @property value the member.
     * @since 1.0.0
     */
    public class Inclusive(public val value: Value) : LexBound {
        override fun equals(other: Any?): Boolean = other is Inclusive && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Inclusive($value)"
    }

    /**
     * The bound excludes [value].
     *
     * @property value the member.
     * @since 1.0.0
     */
    public class Exclusive(public val value: Value) : LexBound {
        override fun equals(other: Any?): Boolean = other is Exclusive && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Exclusive($value)"
    }

    /**
     * No lower bound: `-`.
     *
     * @since 1.0.0
     */
    public object Lowest : LexBound {
        override fun toString(): String = "Lowest"
    }

    /**
     * No upper bound: `+`.
     *
     * @since 1.0.0
     */
    public object Highest : LexBound {
        override fun toString(): String = "Highest"
    }
}
