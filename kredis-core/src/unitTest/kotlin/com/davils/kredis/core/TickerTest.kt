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

package com.davils.kredis.core

import com.davils.kore.core.annotation.DavilsInternal
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration.Companion.seconds

private const val RUNS: Int = 3

@OptIn(DavilsInternal::class, ExperimentalAtomicApi::class, ExperimentalCoroutinesApi::class)
class TickerTest : FunSpec({
    context("a ticker").config(coroutineTestScope = true) {
        test("reports a run that failed and runs again") {
            val runs = AtomicInt(0)
            val causes = mutableListOf<String?>()
            Ticker.start(
                scope = backgroundScope,
                interval = 1.seconds,
                onFailure = { cause -> causes += cause.message },
            ) {
                runs += 1
                error("a failing run")
            }
            testScheduler.advanceTimeBy(RUNS.seconds + 1.seconds / 2)
            runs.load() shouldBe RUNS
            causes shouldBe List(RUNS) { "a failing run" }
        }

        test("stops once a run cancelled its scope") {
            val scope = CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]))
            val runs = AtomicInt(0)
            val causes = mutableListOf<Throwable>()
            val job = Ticker.start(
                scope = scope,
                interval = 1.seconds,
                initialDelay = 0.seconds,
                onFailure = causes::add,
            ) {
                runs += 1
                scope.cancel()
            }
            testScheduler.advanceTimeBy(RUNS.seconds)
            runs.load() shouldBe 1
            job.isCancelled shouldBe true
            causes shouldBe emptyList()
        }
    }
})
