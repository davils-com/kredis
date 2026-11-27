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

package com.davils.kredis.patterns.ratelimit

import com.davils.kontinuity.core.CallRejectedException
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kredis.core.failure.ClientFailure
import kotlin.time.Duration

/**
 * A [LimiterStage] refused a call: its permits were denied, or Redis could not decide on them. The call never ran.
 * The message names only the stage, never the key.
 *
 * @param instance the name of the stage.
 * @property retryAfter how long until the permits are free, or `null` when Redis could not decide.
 * @property failure why Redis could not decide, or `null` when the permits were denied.
 * @since 1.0.0
 */
public class RateLimitedException internal constructor(
    instance: InstanceName,
    public val retryAfter: Duration?,
    public val failure: ClientFailure?,
) : CallRejectedException(
    instance = instance,
    kind = ResilienceKind.RateLimiter,
    message = "The rate limiter $instance refused the call",
)
