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

package com.davils.kredis.sentinel.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kredis.core.Reporter
import com.davils.kredis.sentinel.SentinelEvent

private const val SENTINEL: String = "sentinel"
private const val FAILURE: String = "failure"

internal class SentinelLog(private val reporter: Reporter) {
    fun write(event: SentinelEvent) {
        when (event) {
            is SentinelEvent.Followed -> followed(event)
            is SentinelEvent.Unresolved -> unresolved(event)
            is SentinelEvent.Switched -> switched(event)
            is SentinelEvent.SwitchesRefused -> switchesRefused(event)
            is SentinelEvent.Closed -> closed(event)
        }
    }

    private fun followed(event: SentinelEvent.Followed) {
        reporter.write(LogLevel.Info) {
            field(name = SENTINEL, value = event.sentinel)
            field(name = "primary", value = event.primary.toString())
            field(name = "replicas", value = event.replicas)
            "A primary of Redis is followed"
        }
    }

    private fun unresolved(event: SentinelEvent.Unresolved) {
        reporter.write(LogLevel.Warn) {
            field(name = SENTINEL, value = event.sentinel)
            field(name = FAILURE, value = event.failure.toString())
            "The sentinels named no primary that could be followed"
        }
    }

    private fun switched(event: SentinelEvent.Switched) {
        reporter.write(LogLevel.Info) {
            field(name = SENTINEL, value = event.sentinel)
            "A sentinel announced a failover"
        }
    }

    private fun switchesRefused(event: SentinelEvent.SwitchesRefused) {
        reporter.write(LogLevel.Warn) {
            field(name = SENTINEL, value = event.sentinel)
            field(name = "address", value = event.address.toString())
            field(name = FAILURE, value = event.failure.toString())
            "A sentinel refused the subscription to its failovers"
        }
    }

    private fun closed(event: SentinelEvent.Closed) {
        reporter.write(LogLevel.Info) {
            field(name = SENTINEL, value = event.sentinel)
            "A client of Redis Sentinel was closed"
        }
    }
}
