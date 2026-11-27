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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Tunes a leader election. The heartbeat of a leader is the renewal of [LocksConfiguration]. Invalid options fail
 * the election with a `ClientFailure.Invalid` before it starts.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ElectionOptionsBuilder internal constructor() : ValidatingBuilder<ElectionOptions>() {
    override val subject: String get() = "election options"

    /**
     * How long a process that does not lead waits before it asks again for the first time; one second by default.
     * Every further attempt waits longer, with full jitter, up to [maxRetry], but never past the end of the lease of
     * the leader.
     *
     * @since 1.0.0
     */
    public var retry: Duration = DEFAULT_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The longest a process waits between two attempts; thirty seconds by default, and at least [retry].
     *
     * @since 1.0.0
     */
    public var maxRetry: Duration = DEFAULT_MAX_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ElectionOptions = ElectionOptions(this)

    private companion object {
        private val DEFAULT_RETRY: Duration = 1.seconds
        private val DEFAULT_MAX_RETRY: Duration = 30.seconds
    }
}
