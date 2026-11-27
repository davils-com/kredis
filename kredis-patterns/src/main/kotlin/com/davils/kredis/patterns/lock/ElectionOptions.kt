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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.Rules.lasting
import kotlin.time.Duration

/**
 * The options of a leader election, built by [ElectionOptionsBuilder].
 *
 * @since 1.0.0
 */
public class ElectionOptions internal constructor(builder: ElectionOptionsBuilder) : Validatable {
    /**
     * How long a process that does not lead waits before its first new attempt.
     *
     * @since 1.0.0
     */
    public val retry: Duration = builder.retry

    /**
     * The longest a process waits between two attempts.
     *
     * @since 1.0.0
     */
    public val maxRetry: Duration = builder.maxRetry

    override fun ValidationScope.validate() {
        lasting(::retry, retry, ViolationCodes.INVALID_RETRY)
        lasting(::maxRetry, maxRetry, ViolationCodes.INVALID_RETRY)
        if (retry <= maxRetry) return
        fail(::retry, "must not be longer than the longest retry", ViolationCodes.INVALID_RETRY)
    }

    override fun toString(): String = "ElectionOptions(retry=$retry, maxRetry=$maxRetry)"
}
