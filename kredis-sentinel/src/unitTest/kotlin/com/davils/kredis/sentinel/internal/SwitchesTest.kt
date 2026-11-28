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

package com.davils.kredis.sentinel.internal

import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.pubsub.SubscriptionRefusedException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch

private val REFUSED: ClientFailure = ClientFailure.Server(code = ErrorCode.NoPermission, diagnostic = null)

@OptIn(ExperimentalCoroutinesApi::class)
class SwitchesTest : FunSpec({
    context("the announcements of failovers").config(coroutineTestScope = true) {
        test("wait until they are cancelled once the sentinel refused the subscription") {
            val refusals = mutableListOf<ClientFailure>()
            val refused = flow<String> { throw SubscriptionRefusedException(REFUSED) }
            val collector = backgroundScope.launch { refused.degraded(refusals::add).toList() }

            testScheduler.runCurrent()

            refusals shouldBe listOf(REFUSED)
            collector.isActive shouldBe true
            collector.cancel()
        }

        test("pass every announcement through and every other failure on") {
            val announced = flowOf("a", "b").degraded { error("Never refused") }
            announced.toList() shouldBe listOf("a", "b")
            val broken = flow<String> { throw IllegalStateException("A broken connection") }
            shouldThrow<IllegalStateException> { broken.degraded { error("Never refused") }.toList() }
        }
    }
})
