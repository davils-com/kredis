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

package com.davils.kredis.core.execution

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.reply.Decoders
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val get = command("GET", Decoders.nullable(Decoders.text), Safety.ReadOnly) { key(Key.of("a")) }

private val ping = command("PING", Decoders.status, Safety.ReadOnly)

class QueuedTest : FunSpec({
    context("a pipeline a module builds itself") {
        test("lists its queued commands in order") {
            val pipeline = Pipeline()
            val first = pipeline.queue(get)
            val second = pipeline.queue(ping)
            pipeline.queued shouldBe listOf(first, second)
            pipeline.queued.map { entry -> entry.command } shouldBe listOf(get, ping)
        }
    }

    context("a queued command a module settles itself") {
        test("is not executed until it is settled, and keeps the last result") {
            val queued = Queued(get)
            queued.result shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.NotExecuted))
            queued.settle(Outcome.Success("x"))
            queued.result shouldBe Outcome.Success("x")
            queued.settle(Outcome.Failure(ClientFailure.Closed))
            queued.result shouldBe Outcome.Failure(ClientFailure.Closed)
            queued.toString() shouldBe "Queued(GET)"
        }
    }
})
