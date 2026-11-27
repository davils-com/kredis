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

/**
 * A bound of a range of scores.
 *
 * @since 1.0.0
 */
public sealed interface ScoreBound {
    /**
     * The bound includes [score].
     *
     * @property score the score; NaN is refused when the command is built.
     * @since 1.0.0
     */
    public class Inclusive(public val score: Double) : ScoreBound {
        override fun equals(other: Any?): Boolean = other is Inclusive && other.score.equals(score)

        override fun hashCode(): Int = score.hashCode()

        override fun toString(): String = "Inclusive"
    }

    /**
     * The bound excludes [score].
     *
     * @property score the score; NaN is refused when the command is built.
     * @since 1.0.0
     */
    public class Exclusive(public val score: Double) : ScoreBound {
        override fun equals(other: Any?): Boolean = other is Exclusive && other.score.equals(score)

        override fun hashCode(): Int = score.hashCode()

        override fun toString(): String = "Exclusive"
    }

    /**
     * No lower bound: `-inf`.
     *
     * @since 1.0.0
     */
    public object Lowest : ScoreBound {
        override fun toString(): String = "Lowest"
    }

    /**
     * No upper bound: `+inf`.
     *
     * @since 1.0.0
     */
    public object Highest : ScoreBound {
        override fun toString(): String = "Highest"
    }
}
