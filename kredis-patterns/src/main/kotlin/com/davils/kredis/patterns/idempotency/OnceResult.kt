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

package com.davils.kredis.patterns.idempotency

import com.davils.kredis.core.command.Value

/**
 * What [IdempotencyStore.once] did with a request.
 *
 * @since 1.0.0
 */
public sealed interface OnceResult {
    /**
     * The request was new; its block ran and its result was stored, as far as Redis allowed.
     *
     * @property value the result of the block.
     * @since 1.0.0
     */
    public class Computed(public val value: Value) : OnceResult {
        override fun equals(other: Any?): Boolean = other is Computed && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Computed($value)"
    }

    /**
     * The request was completed before; its block did not run.
     *
     * @property value the stored result.
     * @since 1.0.0
     */
    public class Replayed(public val value: Value) : OnceResult {
        override fun equals(other: Any?): Boolean = other is Replayed && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Replayed($value)"
    }

    /**
     * Another caller holds the request; its block did not run.
     *
     * @since 1.0.0
     */
    public object InProgress : OnceResult {
        override fun toString(): String = "InProgress"
    }
}
