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
 * A range of a sorted set, as `ZRANGE` reads it. Bounds are always given from low to high; a reversed range swaps
 * them on the wire as Redis expects. Only a range by score or by member takes a [Limit], and a range by member
 * answers no scores, so neither mistake can be expressed.
 *
 * @since 1.0.0
 */
public sealed interface Range {
    /**
     * The members from rank [start] to rank [stop], both included.
     *
     * @property start the first rank; negative ranks count from the highest score.
     * @property stop the last rank; negative ranks count from the highest score.
     * @since 1.0.0
     */
    public class ByIndex(public val start: Long, public val stop: Long) : ScoredRange {
        override fun equals(other: Any?): Boolean = other is ByIndex && other.start == start && other.stop == stop

        override fun hashCode(): Int = start.hashCode() * HASH_FACTOR + stop.hashCode()

        override fun toString(): String = "ByIndex($start, $stop)"
    }

    /**
     * The members whose score lies between [min] and [max].
     *
     * @property min the lower bound.
     * @property max the upper bound.
     * @property limit which part of the matches is answered, or `null` for all.
     * @since 1.0.0
     */
    public class ByScore(
        public val min: ScoreBound,
        public val max: ScoreBound,
        public val limit: Limit? = null,
    ) : ScoredRange {
        override fun equals(other: Any?): Boolean =
            other is ByScore && other.min == min && other.max == max && other.limit == limit

        override fun hashCode(): Int = listOf(min, max, limit).hashCode()

        override fun toString(): String = "ByScore($min, $max, limited=${limit != null})"
    }

    /**
     * The members between [min] and [max] in the order of their bytes; meant for sets whose members all have the
     * same score.
     *
     * @property min the lower bound.
     * @property max the upper bound.
     * @property limit which part of the matches is answered, or `null` for all.
     * @since 1.0.0
     */
    public class ByLex(public val min: LexBound, public val max: LexBound, public val limit: Limit? = null) : Range {
        override fun equals(other: Any?): Boolean =
            other is ByLex && other.min == min && other.max == max && other.limit == limit

        override fun hashCode(): Int = listOf(min, max, limit).hashCode()

        override fun toString(): String = "ByLex($min, $max, limited=${limit != null})"
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
