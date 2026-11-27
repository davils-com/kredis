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

package com.davils.kredis.core.execution

import com.davils.kredis.core.failure.ClientFailure

/**
 * How `EXEC` ended a transaction.
 *
 * @since 1.0.0
 */
public sealed interface TransactionResult<out T> {
    /**
     * Every queued command ran; each settled its own result, which may still be an error of the server.
     *
     * @param T the type of the value of the block.
     * @property value the value of the block.
     * @since 1.0.0
     */
    public class Committed<out T>(public val value: T) : TransactionResult<T> {
        override fun equals(other: Any?): Boolean = other is Committed<*> && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Committed"
    }

    /**
     * A watched key changed, so nothing ran.
     *
     * @since 1.0.0
     */
    public object Aborted : TransactionResult<Nothing> {
        override fun toString(): String = "Aborted"
    }

    /**
     * The transaction failed; whether it ran is told by the classification of [failure].
     *
     * @property failure why.
     * @since 1.0.0
     */
    public class Failed(public val failure: ClientFailure) : TransactionResult<Nothing> {
        override fun equals(other: Any?): Boolean = other is Failed && other.failure == failure

        override fun hashCode(): Int = failure.hashCode()

        override fun toString(): String = "Failed($failure)"
    }
}
