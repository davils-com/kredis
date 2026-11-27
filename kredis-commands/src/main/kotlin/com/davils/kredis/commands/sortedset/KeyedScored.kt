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

import com.davils.kredis.core.command.Key

/**
 * A member a blocking pop took from a sorted set, with the key of the set. Its `toString` shows neither the key nor
 * the member.
 *
 * @property key the key of the sorted set the member came from.
 * @property scored the member and its score.
 * @since 1.0.0
 */
public class KeyedScored(public val key: Key, public val scored: Scored) {
    override fun equals(other: Any?): Boolean = other is KeyedScored && other.key == key && other.scored == scored

    override fun hashCode(): Int = key.hashCode() * HASH_FACTOR + scored.hashCode()

    override fun toString(): String = "KeyedScored($key, $scored)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
