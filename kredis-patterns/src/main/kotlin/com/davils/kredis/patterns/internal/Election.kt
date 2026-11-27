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

package com.davils.kredis.patterns.internal

import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.lock.ElectionOptions
import com.davils.kredis.patterns.lock.Leadership
import com.davils.kredis.patterns.lock.Lease
import com.davils.kredis.patterns.lock.Locks
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.withContext
import kotlin.time.Duration

internal class Election(
    private val name: String,
    private val locks: Locks,
    options: ElectionOptions,
    private val state: MutableStateFlow<Leadership>,
) {
    private val pacer = Pacer(exponential(initial = options.retry, maximum = options.maxRetry).jittered(Jitter.Full))

    suspend fun run() {
        try {
            var round = contend()
            while (round != Round.Ended) {
                if (round == Round.Led) pacer.reset()
                locks.released(name, minOf(a = pacer.next(), b = round.limit))
                round = contend()
            }
        } finally {
            publish(Leadership.Lost)
        }
    }

    private suspend fun contend(): Round {
        val attempt = locks.contender(name).acquire(Duration.ZERO)
        locks.telemetry.counted(attempt.outcome)
        return when (attempt) {
            is Attempt.Won -> led(attempt.lease)
            is Attempt.Held -> followed(attempt.ttl)
            is Attempt.Broken -> missed(attempt.failure)
        }
    }

    private suspend fun led(lease: Lease): Round {
        publish(Leadership.Leading(lease.fence))
        try {
            locks.watchdog(lease).watch()
        } finally {
            publish(Leadership.Lost)
            withContext(NonCancellable) { lease.release() }
        }
        return Round.Led
    }

    private fun followed(ttl: Duration): Round {
        publish(Leadership.Following)
        return Round.Followed(ttl)
    }

    private fun missed(failure: ClientFailure): Round {
        publish(Leadership.Lost)
        if (failure == ClientFailure.Closed) return Round.Ended
        return Round.Missed
    }

    private fun publish(leadership: Leadership) {
        val previous = state.getAndUpdate { leadership }
        val isLeading = leadership is Leadership.Leading
        if (isLeading != previous is Leadership.Leading) locks.telemetry.leading(isLeading)
    }
}
