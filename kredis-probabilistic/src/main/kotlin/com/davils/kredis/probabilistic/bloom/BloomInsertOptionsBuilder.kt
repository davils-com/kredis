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

package com.davils.kredis.probabilistic.bloom

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.command.Value

/**
 * Describes how `BF.INSERT` adds items and, unless [isCreating] is off, creates the filter it adds them to. Not
 * thread safe; it is used once, inside the block of [Bloom.insert].
 *
 * @since 1.0.0
 */
@DavilsDsl
public class BloomInsertOptionsBuilder internal constructor(internal val items: List<Value>) :
    ValidatingBuilder<BloomInsertOptions>() {
    override val subject: String get() = "Bloom insertion"

    /**
     * The capacity of a filter that is created, at least 1, or `null` for the default of the server, which it is by
     * default. It cannot be combined with turning [isCreating] off.
     *
     * @since 1.0.0
     */
    public var capacity: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The error rate of a filter that is created, strictly between 0 and 1, or `null` for the default of the server,
     * which it is by default. It cannot be combined with turning [isCreating] off.
     *
     * @since 1.0.0
     */
    public var errorRate: Double? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The growth factor of a filter that is created, at least 1, or `null` for the default of the server, which it is
     * by default. It cannot be combined with [isNonScaling].
     *
     * @since 1.0.0
     */
    public var expansion: Long? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a filter that is created refuses to grow; `false` by default.
     *
     * @since 1.0.0
     */
    public var isNonScaling: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a missing filter is created; `true` by default. When it is off, a missing filter fails the command.
     *
     * @since 1.0.0
     */
    public var isCreating: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): BloomInsertOptions = BloomInsertOptions(this)
}
