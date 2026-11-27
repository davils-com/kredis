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

package com.davils.kredis.probabilistic.cuckoo

/**
 * What `CF.INSERTNX` did with an item.
 *
 * @since 1.0.0
 */
public enum class CuckooInsertion(internal val code: Long) {
    /**
     * The item was added.
     *
     * @since 1.0.0
     */
    Added(1),

    /**
     * The item may already have been in the filter, so it was not added.
     *
     * @since 1.0.0
     */
    Present(0),

    /**
     * The filter is full, so the item was not added.
     *
     * @since 1.0.0
     */
    Full(-1),
    ;

    internal companion object {
        private val byCode: Map<Long, CuckooInsertion> = entries.associateBy { insertion -> insertion.code }

        fun of(code: Long): CuckooInsertion? = byCode[code]
    }
}
