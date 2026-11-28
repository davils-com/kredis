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

package com.davils.kredis.serialization

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Decides how much a codec decodes at most. Bytes that Redis hands back may come from anyone who can write the key, so
 * a codec checks their size and their nesting before it decodes them.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class DecodeLimitsBuilder internal constructor() : ValidatingBuilder<DecodeLimits>() {
    override val subject: String get() = "decode limits"

    /**
     * The most bytes of a value, from 1 to [Limits.MAX_BYTES]; 16 MiB by default.
     *
     * @since 1.0.0
     */
    public var maxBytes: Int = DEFAULT_MAX_BYTES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The deepest nesting of a JSON or CBOR value, and of the type of a ProtoBuf codec, from 1 to [Limits.MAX_DEPTH];
     * 64 by default. Every array, object and map counts as one level, and so does every class, list, map and
     * polymorphic value of the type of a ProtoBuf codec.
     *
     * @since 1.0.0
     */
    public var maxDepth: Int = DEFAULT_MAX_DEPTH
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): DecodeLimits = DecodeLimits(this)

    /**
     * The defaults of the limits.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most bytes of a value unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_BYTES: Int = 16 * 1_024 * 1_024

        /**
         * The deepest nesting of a value unless another depth is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_DEPTH: Int = 64
    }
}
