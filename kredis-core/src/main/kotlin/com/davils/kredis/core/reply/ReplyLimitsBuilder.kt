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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Decides how large a reply of the server may grow before the client closes the connection. Every limit is checked
 * while the reply is read, before the memory for it is taken, so a hostile or broken server cannot make the client
 * grow without bound.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ReplyLimitsBuilder internal constructor() : ValidatingBuilder<ReplyLimits>() {
    override val subject: String get() = "reply limits"

    /**
     * The longest bulk string, in bytes, from 1 to `Limits.MAX_BULK_LENGTH`; 512 MiB by default.
     *
     * @since 1.0.0
     */
    public var maxBulkLength: Int = DEFAULT_MAX_BULK_LENGTH
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most elements of one aggregate, from 1 to `Limits.MAX_AGGREGATE_SIZE`; one million by default.
     *
     * @since 1.0.0
     */
    public var maxAggregateSize: Int = DEFAULT_MAX_AGGREGATE_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most elements of a whole reply, nested ones included; eight million by default.
     *
     * @since 1.0.0
     */
    public var maxElements: Long = DEFAULT_MAX_ELEMENTS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most bytes of a whole reply, nested ones included; 512 MiB by default.
     *
     * @since 1.0.0
     */
    public var maxReplyBytes: Long = DEFAULT_MAX_REPLY_BYTES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The deepest nesting of aggregates, from 1 to `Limits.MAX_DEPTH`; 32 by default.
     *
     * @since 1.0.0
     */
    public var maxDepth: Int = DEFAULT_MAX_DEPTH
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The longest line, in bytes, from 64 to `Limits.MAX_LINE_LENGTH`; 64 KiB by default.
     *
     * @since 1.0.0
     */
    public var maxLineLength: Int = DEFAULT_MAX_LINE_LENGTH
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ReplyLimits = ReplyLimits(this)

    /**
     * The defaults of the limits of a reply.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The longest bulk string unless another length is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_BULK_LENGTH: Int = 512 * 1_024 * 1_024

        /**
         * The most elements of one aggregate unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_AGGREGATE_SIZE: Int = 1_048_576

        /**
         * The most elements of a whole reply unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_ELEMENTS: Long = 8_388_608L

        /**
         * The most bytes of a whole reply unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_REPLY_BYTES: Long = 536_870_912L

        /**
         * The deepest nesting unless another depth is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_DEPTH: Int = 32

        /**
         * The longest line unless another length is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_LINE_LENGTH: Int = 65_536
    }
}
