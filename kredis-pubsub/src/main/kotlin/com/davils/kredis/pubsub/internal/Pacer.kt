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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.pubsub.internal

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.core.backoff.Backoff
import com.davils.kontinuity.core.backoff.delayBefore
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.random.SecureEntropy
import kotlinx.coroutines.delay
import kotlin.time.Duration

internal class Pacer(private val backoff: Backoff, private val entropy: Entropy = Entropy(SecureEntropy::nextLong)) {
    private var attempt: Int = 1

    private var previous: Duration = Duration.ZERO

    suspend fun pause() {
        attempt = (attempt + 1).coerceAtMost(MAX_ATTEMPT)
        val pause = backoff.delayBefore(attempt = attempt, previous = previous, entropy = entropy)
        previous = pause
        delay(pause)
    }

    fun reset() {
        attempt = 1
        previous = Duration.ZERO
    }

    private companion object {
        private const val MAX_ATTEMPT: Int = 64
    }
}
