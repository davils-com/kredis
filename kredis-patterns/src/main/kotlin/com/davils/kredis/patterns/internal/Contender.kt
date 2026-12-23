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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Value
import com.davils.kredis.patterns.lock.Lease
import com.davils.kredis.patterns.lock.LocksConfiguration
import com.davils.kredis.scripting.evaluate
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration

internal class Contender(
    private val name: String,
    private val keys: LockKeys,
    private val commands: Commands,
    private val configuration: LocksConfiguration,
    private val signals: ReleaseSignals,
) {
    private val token: String = Tokens.next()

    suspend fun acquire(wait: Duration): Attempt {
        val first = attempt()
        if (first !is Attempt.Held || !wait.isPositive()) return first
        return waited(first, wait)
    }

    @OptIn(FlowPreview::class)
    private suspend fun waited(first: Attempt.Held, wait: Duration): Attempt = coroutineScope {
        val deadline = configuration.timeSource.markNow() + wait
        val released = signals.released(keys.channel).produceIn(this)
        try {
            polled(first, deadline, released)
        } finally {
            released.cancel()
        }
    }

    private suspend fun polled(first: Attempt, deadline: ComparableTimeMark, released: ReceiveChannel<Unit>): Attempt {
        var attempt = first
        while (attempt is Attempt.Held && paused(deadline, attempt.ttl, released)) attempt = attempt()
        return attempt
    }

    private suspend fun paused(deadline: ComparableTimeMark, ttl: Duration, released: ReceiveChannel<Unit>): Boolean {
        val remaining = -deadline.elapsedNow()
        if (!remaining.isPositive()) return false
        val expiry = ttl.takeIf { left -> left.isPositive() } ?: configuration.retryInterval
        withTimeoutOrNull(minOf(a = remaining, b = expiry, c = configuration.retryInterval)) { released.receive() }
        return true
    }

    private suspend fun attempt(): Attempt {
        val sent = configuration.timeSource.markNow()
        val granted = commands.evaluate(
            script = LockScripts.acquire,
            keys = listOf(keys.lock, keys.fence),
            arguments = listOf(Value.of(token), Lua.millis(configuration.leaseTime)),
        )
        return when (granted) {
            is Outcome.Success -> attemptOf(granted.value, sent)
            is Outcome.Failure -> Attempt.Broken(granted.failure)
        }
    }

    private fun attemptOf(grant: LockGrant, sent: ComparableTimeMark): Attempt = when (grant) {
        is LockGrant.Granted -> {
            Attempt.Won(
                Lease(
                    name = name,
                    fence = grant.fence,
                    token = token,
                    keys = keys,
                    commands = commands,
                    leaseTime = configuration.leaseTime,
                    acquired = sent,
                ),
            )
        }

        is LockGrant.Held -> {
            Attempt.Held(grant.ttl)
        }
    }
}
