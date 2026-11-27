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

package com.davils.kredis.commands.stream

/**
 * How a stream is trimmed, by `XTRIM` or along with `XADD`.
 *
 * @since 1.0.0
 */
public sealed interface StreamTrim {
    /**
     * Whether the server may keep a few more entries than asked for, as `~` allows, which is much cheaper.
     *
     * @since 1.0.0
     */
    public val isApproximate: Boolean

    /**
     * Keeps at most [length] entries, the newest.
     *
     * @property length how many entries are kept.
     * @property isApproximate whether the server may keep a few more.
     * @since 1.0.0
     */
    public class MaxLength(public val length: Long, override val isApproximate: Boolean = false) : StreamTrim {
        override fun equals(other: Any?): Boolean =
            other is MaxLength && other.length == length && other.isApproximate == isApproximate

        override fun hashCode(): Int = length.hashCode() * HASH_FACTOR + isApproximate.hashCode()

        override fun toString(): String = "MaxLength($length, approximate=$isApproximate)"
    }

    /**
     * Removes the entries whose id is lower than [id].
     *
     * @property id the lowest id that is kept.
     * @property isApproximate whether the server may keep a few more.
     * @since 1.0.0
     */
    public class MinId(public val id: StreamId, override val isApproximate: Boolean = false) : StreamTrim {
        override fun equals(other: Any?): Boolean =
            other is MinId && other.id == id && other.isApproximate == isApproximate

        override fun hashCode(): Int = id.hashCode() * HASH_FACTOR + isApproximate.hashCode()

        override fun toString(): String = "MinId($id, approximate=$isApproximate)"
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
