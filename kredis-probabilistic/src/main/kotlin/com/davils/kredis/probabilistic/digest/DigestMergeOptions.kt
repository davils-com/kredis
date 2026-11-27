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

package com.davils.kredis.probabilistic.digest

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.command.Key
import com.davils.kredis.probabilistic.internal.POSITIVE
import com.davils.kredis.probabilistic.internal.entries
import com.davils.kredis.probabilistic.internal.shown
import com.davils.kredis.probabilistic.internal.size

/**
 * A merge of t-digests as [DigestMergeOptionsBuilder] describes it. Its `toString` never shows the keys.
 *
 * @since 1.0.0
 */
public class DigestMergeOptions internal constructor(builder: DigestMergeOptionsBuilder) : Validatable {
    /**
     * The keys of the t-digests to merge, 1 to `Limits.MAX_ITEMS`.
     *
     * @since 1.0.0
     */
    public val sources: List<Key> = builder.sources.immutableList()

    /**
     * The compression of the merged t-digest, or `null` for the largest compression of the sources.
     *
     * @since 1.0.0
     */
    public val compression: Long? = builder.compression

    /**
     * Whether the destination is replaced instead of merged into.
     *
     * @since 1.0.0
     */
    public val isOverriding: Boolean = builder.isOverriding

    override fun ValidationScope.validate() {
        entries(::sources, sources.size)
        size(::compression, compression, POSITIVE)
    }

    override fun toString(): String =
        "DigestMergeOptions(${sources.size} sources, compression=${shown(compression)}, isOverriding=$isOverriding)"
}
