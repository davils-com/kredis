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
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.sentinel.SentinelEvent
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.S1
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "orders"

class SentinelLogTest : FunSpec({
    context("the log") {
        test("writes every event on its level with a constant message and its fields") {
            val logger = RecordingLogger()
            val log = SentinelLog(Reporter(root = logger, failures = null, component = "sentinel", name = NAME))
            listOf(
                SentinelEvent.Followed(sentinel = NAME, primary = P, replicas = 1),
                SentinelEvent.Unresolved(NAME, ClientFailure.Closed),
                SentinelEvent.Switched(NAME),
                SentinelEvent.SwitchesRefused(sentinel = NAME, address = S1, failure = ClientFailure.Closed),
                SentinelEvent.Closed(NAME),
            ).forEach(log::write)
            logger.records.map { record -> record.toString() } shouldBe listOf(
                "Info kredis.sentinel: A primary of Redis is followed " +
                    "{sentinel=orders, primary=127.0.0.1:6379, replicas=1}",
                "Warn kredis.sentinel: The sentinels named no primary that could be followed " +
                    "{sentinel=orders, failure=Closed}",
                "Info kredis.sentinel: A sentinel announced a failover {sentinel=orders}",
                "Warn kredis.sentinel: A sentinel refused the subscription to its failovers " +
                    "{sentinel=orders, address=127.0.0.1:26379, failure=Closed}",
                "Info kredis.sentinel: A client of Redis Sentinel was closed {sentinel=orders}",
            )
        }
    }
})
