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

package com.davils.kredis.probabilistic.cuckoo

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Value
import com.davils.kredis.probabilistic.ViolationCodes
import com.davils.kredis.probabilistic.internal.POSITIVE
import com.davils.kredis.probabilistic.internal.entries
import com.davils.kredis.probabilistic.internal.shown
import com.davils.kredis.probabilistic.internal.size

/**
 * An insertion into a cuckoo filter as [CuckooInsertOptionsBuilder] describes it. Its `toString` never shows the
 * items.
 *
 * @since 1.0.0
 */
public class CuckooInsertOptions internal constructor(builder: CuckooInsertOptionsBuilder) : Validatable {
    /**
     * The items, 1 to `Limits.MAX_ITEMS`.
     *
     * @since 1.0.0
     */
    public val items: List<Value> = builder.items.immutableList()

    /**
     * The capacity of a filter that is created, or `null` for the default of the server.
     *
     * @since 1.0.0
     */
    public val capacity: Long? = builder.capacity

    /**
     * Whether a missing filter is created.
     *
     * @since 1.0.0
     */
    public val isCreating: Boolean = builder.isCreating

    override fun ValidationScope.validate() {
        entries(::items, items.size)
        size(::capacity, capacity, POSITIVE)
        if (isCreating || capacity == null) return
        fail(::isCreating, "must be on to set the capacity", ViolationCodes.MISMATCH)
    }

    override fun toString(): String =
        "CuckooInsertOptions(${items.size} items, capacity=${shown(capacity)}, isCreating=$isCreating)"
}
