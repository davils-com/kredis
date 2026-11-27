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

package com.davils.kredis.probabilistic.digest

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.command.Key

/**
 * Describes how `TDIGEST.MERGE` merges t-digests. Not thread safe; it is used once, inside the block of
 * [Digest.merge].
 *
 * @since 1.0.0
 */
@DavilsDsl
public class DigestMergeOptionsBuilder internal constructor(internal val sources: List<Key>) :
    ValidatingBuilder<DigestMergeOptions>() {
    override val subject: String get() = "t-digest merge"

    /**
     * The compression of the merged t-digest, at least 1, or `null`, as it is by default, for the largest
     * compression of the sources.
     *
     * @since 1.0.0
     */
    public var compression: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the destination is replaced instead of merged into; `false` by default.
     *
     * @since 1.0.0
     */
    public var isOverriding: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): DigestMergeOptions = DigestMergeOptions(this)
}
