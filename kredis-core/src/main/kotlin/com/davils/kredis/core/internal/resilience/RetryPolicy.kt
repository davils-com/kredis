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

package com.davils.kredis.core.internal.resilience

import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.FailureClass

internal class RetryPolicy(isUncertainRetried: Boolean) {
    private val transient: Set<FailureClass> = setOf(FailureClass.Transient)

    private val uncertain: Set<FailureClass> = setOf(FailureClass.Transient, FailureClass.Uncertain)

    private val idempotent: Set<FailureClass> = uncertain.takeIf { isUncertainRetried } ?: transient

    fun retried(safety: Safety): Set<FailureClass> = when (safety) {
        Safety.ReadOnly -> uncertain
        Safety.Idempotent -> idempotent
        Safety.Unsafe -> transient
    }

    companion object {
        fun isRetryable(failure: ClientFailure, retried: Set<FailureClass>): Boolean = when (failure) {
            is ClientFailure.Rejected, ClientFailure.Closed, is ClientFailure.Invalid, is ClientFailure.Unsupported,
            is ClientFailure.Decode, is ClientFailure.Tls,
            -> false

            is ClientFailure.Server, is ClientFailure.Connection, is ClientFailure.Timeout, is ClientFailure.Protocol,
            is ClientFailure.Unavailable,
            -> failure.classification in retried
        }

        fun isServerFault(failure: ClientFailure): Boolean = when (failure) {
            is ClientFailure.Connection, is ClientFailure.Tls, is ClientFailure.Timeout, is ClientFailure.Protocol,
            -> true

            is ClientFailure.Server -> failure.classification == FailureClass.Transient

            is ClientFailure.Rejected, ClientFailure.Closed, is ClientFailure.Invalid, is ClientFailure.Unsupported,
            is ClientFailure.Decode, is ClientFailure.Unavailable,
            -> false
        }
    }
}
