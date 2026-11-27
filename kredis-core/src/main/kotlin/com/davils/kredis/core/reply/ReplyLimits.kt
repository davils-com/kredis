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

package com.davils.kredis.core.reply

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.ViolationCodes
import com.davils.kredis.core.internal.validation.within

/**
 * The limits of a reply as [ReplyLimitsBuilder] describes them.
 *
 * @since 1.0.0
 */
public class ReplyLimits internal constructor(builder: ReplyLimitsBuilder) : Validatable {
    /**
     * The longest bulk string, in bytes.
     *
     * @since 1.0.0
     */
    public val maxBulkLength: Int = builder.maxBulkLength

    /**
     * The most elements of one aggregate.
     *
     * @since 1.0.0
     */
    public val maxAggregateSize: Int = builder.maxAggregateSize

    /**
     * The most elements of a whole reply.
     *
     * @since 1.0.0
     */
    public val maxElements: Long = builder.maxElements

    /**
     * The most bytes of a whole reply.
     *
     * @since 1.0.0
     */
    public val maxReplyBytes: Long = builder.maxReplyBytes

    /**
     * The deepest nesting of aggregates.
     *
     * @since 1.0.0
     */
    public val maxDepth: Int = builder.maxDepth

    /**
     * The longest line, in bytes.
     *
     * @since 1.0.0
     */
    public val maxLineLength: Int = builder.maxLineLength

    override fun ValidationScope.validate() {
        within(::maxBulkLength, maxBulkLength, 1..Limits.MAX_BULK_LENGTH)
        within(::maxAggregateSize, maxAggregateSize, 1..Limits.MAX_AGGREGATE_SIZE)
        within(::maxDepth, maxDepth, 1..Limits.MAX_DEPTH)
        within(::maxLineLength, maxLineLength, MIN_LINE_LENGTH..Limits.MAX_LINE_LENGTH)
        if (maxElements < 1L) fail(::maxElements, "must be at least 1", ViolationCodes.INVALID_SIZE)
        if (maxReplyBytes >= maxLineLength.toLong()) return
        fail(::maxReplyBytes, "must be at least maxLineLength", ViolationCodes.INVALID_SIZE)
    }

    override fun toString(): String = "ReplyLimits(maxBulkLength=$maxBulkLength, maxAggregateSize=$maxAggregateSize, " +
        "maxElements=$maxElements, maxReplyBytes=$maxReplyBytes, maxDepth=$maxDepth, maxLineLength=$maxLineLength)"

    private companion object {
        private const val MIN_LINE_LENGTH: Int = 64
    }
}
