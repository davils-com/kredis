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

package com.davils.kredis.sentinel

import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.Q
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val NAME: String = "s"
private const val OTHER: String = "t"

private val FAILURE: ClientFailure = ClientFailure.Closed
private val OTHER_FAILURE: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.TooLarge)

private fun events(): List<SentinelEvent> = listOf(
    SentinelEvent.Followed(sentinel = NAME, primary = P, replicas = 1),
    SentinelEvent.Unresolved(NAME, FAILURE),
    SentinelEvent.Switched(NAME),
    SentinelEvent.Closed(NAME),
)

class ValuesTest : FunSpec({
    context("an event") {
        test("is equal to an event with the same values only") {
            val others = listOf(
                listOf(
                    SentinelEvent.Followed(sentinel = OTHER, primary = P, replicas = 1),
                    SentinelEvent.Followed(sentinel = NAME, primary = Q, replicas = 1),
                    SentinelEvent.Followed(sentinel = NAME, primary = P, replicas = 2),
                ),
                listOf(SentinelEvent.Unresolved(OTHER, FAILURE), SentinelEvent.Unresolved(NAME, OTHER_FAILURE)),
                listOf(SentinelEvent.Switched(OTHER)),
                listOf(SentinelEvent.Closed(OTHER)),
            )

            val all = events()
            all shouldBe events()
            all.map(SentinelEvent::hashCode) shouldBe events().map(SentinelEvent::hashCode)
            val pairs = all.zip(others)
            pairs.forEach { (event, variants) -> variants.forEach { other -> event shouldNotBe other } }
            events().forEach { event -> event shouldNotBe NAME }
            events().map(SentinelEvent::sentinel) shouldBe List(events().size) { NAME }
        }

        test("shows the client and addresses but never the name of the primary") {
            events().map(SentinelEvent::toString) shouldBe listOf(
                "Followed(sentinel=s, primary=$P, replicas=1)",
                "Unresolved(sentinel=s, failure=Closed)",
                "Switched(sentinel=s)",
                "Closed(sentinel=s)",
            )
        }
    }
})
