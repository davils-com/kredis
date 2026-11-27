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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.core.tracking

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kredis.core.command.Key

/**
 * What a near cache must forget because the server reported a change.
 *
 * @since 1.0.0
 */
public sealed interface Invalidation {
    /**
     * These keys changed.
     *
     * @param keys the keys.
     * @since 1.0.0
     */
    public class Changed(keys: List<Key>) : Invalidation {
        /**
         * The keys.
         *
         * @since 1.0.0
         */
        public val keys: List<Key> = keys.immutableList()

        override fun equals(other: Any?): Boolean = other is Changed && other.keys == keys

        override fun hashCode(): Int = keys.hashCode()

        override fun toString(): String = "Changed(${keys.size})"
    }

    /**
     * Every key may have changed: the server flushed its data or a tracked connection broke.
     *
     * @since 1.0.0
     */
    public object Everything : Invalidation {
        override fun toString(): String = "Everything"
    }
}
