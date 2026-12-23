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
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.queue.DeadLetterReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "orders"

class PatternLogTest : FunSpec({
    context("the log") {
        test("writes every event on its level with a constant message and its fields") {
            val logger = RecordingLogger()
            val log = PatternLog(Reporter(root = logger, failures = null, component = "patterns", name = NAME))
            listOf(
                PatternEvent.LeaseLost(NAME),
                PatternEvent.RenewalFailed(NAME, ClientFailure.Closed),
                PatternEvent.LeadershipChanged(NAME, isLeading = true),
                PatternEvent.ResultUnstored(NAME, null),
                PatternEvent.ResultUnstored(NAME, ClientFailure.Closed),
                PatternEvent.ConsumerInterrupted(source = NAME, failure = ClientFailure.Closed, attempt = 2),
                PatternEvent.DeadLettered(NAME, DeadLetterReason.Exhausted),
            ).forEach(log::write)
            logger.records.map { record -> record.toString() } shouldBe listOf(
                "Warn kredis.patterns: A lease was lost while it was held {source=orders}",
                "Warn kredis.patterns: A lease could not be renewed {source=orders, failure=Closed}",
                "Info kredis.patterns: The leadership of this process changed {source=orders, leading=true}",
                "Warn kredis.patterns: The result of an idempotent request could not be stored " +
                    "{source=orders, failure=null}",
                "Warn kredis.patterns: The result of an idempotent request could not be stored " +
                    "{source=orders, failure=Closed}",
                "Warn kredis.patterns: A consumer of a queue was interrupted " +
                    "{source=orders, failure=Closed, attempt=2}",
                "Warn kredis.patterns: An entry of a queue became a dead letter {source=orders, reason=exhausted}",
            )
        }
    }
})
