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

package com.davils.kredis.patterns.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kredis.core.Reporter
import com.davils.kredis.patterns.PatternEvent

private const val SOURCE: String = "source"
private const val FAILURE: String = "failure"

internal class PatternLog(private val reporter: Reporter) {
    fun write(event: PatternEvent) {
        when (event) {
            is PatternEvent.LeaseLost -> leaseLost(event)
            is PatternEvent.RenewalFailed -> renewalFailed(event)
            is PatternEvent.LeadershipChanged -> leadershipChanged(event)
            is PatternEvent.ResultUnstored -> resultUnstored(event)
            is PatternEvent.ConsumerInterrupted -> consumerInterrupted(event)
            is PatternEvent.DeadLettered -> deadLettered(event)
        }
    }

    private fun leaseLost(event: PatternEvent.LeaseLost) {
        reporter.write(LogLevel.Warn) {
            field(name = SOURCE, value = event.source)
            "A lease was lost while it was held"
        }
    }

    private fun renewalFailed(event: PatternEvent.RenewalFailed) {
        reporter.write(LogLevel.Warn) {
            field(name = SOURCE, value = event.source)
            field(name = FAILURE, value = event.failure.toString())
            "A lease could not be renewed"
        }
    }

    private fun leadershipChanged(event: PatternEvent.LeadershipChanged) {
        reporter.write(LogLevel.Info) {
            field(name = SOURCE, value = event.source)
            field(name = "leading", value = event.isLeading)
            "The leadership of this process changed"
        }
    }

    private fun resultUnstored(event: PatternEvent.ResultUnstored) {
        reporter.write(LogLevel.Warn) {
            field(name = SOURCE, value = event.source)
            field(name = FAILURE, value = event.failure?.toString())
            "The result of an idempotent request could not be stored"
        }
    }

    private fun consumerInterrupted(event: PatternEvent.ConsumerInterrupted) {
        reporter.write(LogLevel.Warn) {
            field(name = SOURCE, value = event.source)
            field(name = FAILURE, value = event.failure.toString())
            field(name = "attempt", value = event.attempt)
            "A consumer of a queue was interrupted"
        }
    }

    private fun deadLettered(event: PatternEvent.DeadLettered) {
        reporter.write(LogLevel.Warn) {
            field(name = SOURCE, value = event.source)
            field(name = "reason", value = event.reason.id)
            "An entry of a queue became a dead letter"
        }
    }
}
