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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The limits of a codec as [DecodeLimitsBuilder] describes them.
 *
 * @since 1.0.0
 */
public class DecodeLimits internal constructor(builder: DecodeLimitsBuilder) : Validatable {
    /**
     * The most bytes of a value.
     *
     * @since 1.0.0
     */
    public val maxBytes: Int = builder.maxBytes

    /**
     * The deepest nesting of a JSON or CBOR value, and of the type of a ProtoBuf codec.
     *
     * @since 1.0.0
     */
    public val maxDepth: Int = builder.maxDepth

    override fun ValidationScope.validate() {
        if (maxBytes !in 1..Limits.MAX_BYTES) {
            fail(::maxBytes, "must be between 1 and ${Limits.MAX_BYTES}", ViolationCodes.INVALID_LIMIT)
        }
        if (maxDepth in 1..Limits.MAX_DEPTH) return
        fail(::maxDepth, "must be between 1 and ${Limits.MAX_DEPTH}", ViolationCodes.INVALID_LIMIT)
    }

    override fun toString(): String = "DecodeLimits(maxBytes=$maxBytes, maxDepth=$maxDepth)"

    /**
     * The limits by default.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The limits unless others are described.
         *
         * @since 1.0.0
         */
        public val DEFAULT: DecodeLimits = DecodeLimitsBuilder().build()
    }
}
