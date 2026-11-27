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

package com.davils.kredis.core.internal.telemetry

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kredis.core.ClientConfiguration
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

internal object HealthJudge {
    private val EXPIRY_WARNING: Duration = 14.days

    fun judged(
        configuration: ClientConfiguration,
        isClosed: Boolean,
        isUnreachable: Boolean,
        isDegraded: Boolean,
    ): Health {
        val now = configuration.telemetry.clock.now()
        val expiry = expiryOf(configuration)
        val isExpired = expiry != null && expiry <= now
        if (isClosed || isUnreachable || isExpired) return Health.down(reasonOf(isClosed))
        val isExpiring = expiry != null && expiry - EXPIRY_WARNING <= now
        return Health.degraded(ReasonCode.StateMatched).takeIf { isDegraded || isExpiring } ?: Health.Up
    }

    private fun expiryOf(configuration: ClientConfiguration): Instant? = configuration.tls.context?.run {
        keyManager.identities.minOfOrNull { identity -> identity.certificate.notAfter }
    }

    private fun reasonOf(isClosed: Boolean): ReasonCode {
        if (isClosed) return ReasonCode.Reported
        return ReasonCode.CheckFailed
    }
}
