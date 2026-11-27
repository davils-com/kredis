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

package com.davils.kredis.patterns.lock

import com.davils.kredis.core.failure.ClientFailure

/**
 * Why a lock was not acquired or its block did not finish under it.
 *
 * @since 1.0.0
 */
public sealed interface LockFailure {
    /**
     * Another owner held the lock for as long as the caller waited.
     *
     * @since 1.0.0
     */
    public object Busy : LockFailure {
        override fun toString(): String = "Busy"
    }

    /**
     * The lease ran out or was taken over while the block ran, so the block was cancelled.
     *
     * @since 1.0.0
     */
    public object Lost : LockFailure {
        override fun toString(): String = "Lost"
    }

    /**
     * Redis could not be asked, or the name of the lock is invalid, which is a [ClientFailure.Invalid].
     *
     * @property cause the failure of the client.
     * @since 1.0.0
     */
    public class Failed(public val cause: ClientFailure) : LockFailure {
        override fun equals(other: Any?): Boolean = other is Failed && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "Failed($cause)"
    }
}
