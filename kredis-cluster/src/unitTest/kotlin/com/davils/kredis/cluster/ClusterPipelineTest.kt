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

package com.davils.kredis.cluster

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.FakeCluster
import com.davils.kredis.cluster.fixture.FakePeer
import com.davils.kredis.cluster.fixture.FakeShard
import com.davils.kredis.cluster.fixture.HALVES
import com.davils.kredis.cluster.fixture.HIGH_KEY
import com.davils.kredis.cluster.fixture.HIGH_SLOT
import com.davils.kredis.cluster.fixture.LOWER
import com.davils.kredis.cluster.fixture.LOW_KEY
import com.davils.kredis.cluster.fixture.UNSERVED
import com.davils.kredis.cluster.fixture.clusterOf
import com.davils.kredis.cluster.fixture.connectorOf
import com.davils.kredis.cluster.fixture.get
import com.davils.kredis.cluster.fixture.keys
import com.davils.kredis.cluster.fixture.ping
import com.davils.kredis.cluster.fixture.served
import com.davils.kredis.cluster.fixture.serverCode
import com.davils.kredis.core.Limits
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val TOO_LARGE: ClientFailure = ClientFailure.Unsupported(UnsupportedReason.TooLarge)

class ClusterPipelineTest : FunSpec({
    context("a pipeline").config(coroutineTestScope = true) {
        test("sends one batch per node and settles every result in the order of the batch") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)

            val queued = cluster.pipeline {
                listOf(queue(get(HIGH_KEY)), queue(get(LOW_KEY)), queue(get(HIGH_KEY)), queue(ping), queue(ping))
            }

            val results = (queued as Outcome.Success).value.map { entry -> entry.result }
            results shouldBe listOf(served(B), served(A), served(B), served(A), served(A))
            connector.last(A).pipelines shouldBe 1
            connector.last(B).pipelines shouldBe 1
        }

        test("settles commands that span slots or whose slot no node serves and sends the others") {
            val connector = connectorOf(FakeCluster(listOf(FakeShard(LOWER, A))))
            val cluster = clusterOf(connector)

            val queued = cluster.pipeline {
                listOf(queue(keys(LOW_KEY, HIGH_KEY)), queue(get(HIGH_KEY)), queue(get(LOW_KEY)))
            }

            val results = (queued as Outcome.Success).value.map { entry -> entry.result }
            results.first() shouldBe Outcome.Failure(ClientFailure.Unsupported(UnsupportedReason.CrossSlot))
            results[1] shouldBe UNSERVED
            results.last() shouldBe served(A)
        }

        test("sends a redirected command again on its own") {
            val fake = FakeCluster(HALVES)
            val connector = connectorOf(fake)
            val cluster = clusterOf(connector)
            fake.move(HIGH_SLOT, A)

            val queued = cluster.pipeline { queue(get(HIGH_KEY)) }

            (queued as Outcome.Success).value.result shouldBe served(A)
            connector.last(B).pipelines shouldBe 1
        }

        test("fails with the node whose batch failed while the other nodes settle their results") {
            val connector = connectorOf(FakeCluster(HALVES))
            val cluster = clusterOf(connector)
            cluster.execute(get(HIGH_KEY))
            val broken = ClientFailure.Unsupported(UnsupportedReason.StatefulCommand)
            connector.last(B).pipelineFailure = broken
            var low: Queued<String>? = null
            var high: Queued<String>? = null

            val result = cluster.pipeline {
                low = queue(get(LOW_KEY))
                high = queue(get(HIGH_KEY))
            }

            result shouldBe Outcome.Failure(broken)
            low?.result shouldBe served(A)
            high?.result shouldBe Outcome.Failure(broken)
        }

        test("passes a malformed redirect through as the result of its command") {
            val fake = FakeCluster(HALVES)
            fake.forge(HIGH_SLOT, "MOVED nonsense")
            val cluster = clusterOf(connectorOf(fake))

            val queued = cluster.pipeline { queue(get(HIGH_KEY)) }

            (queued as Outcome.Success).value.result.serverCode() shouldBe ErrorCode.Moved
        }

        test("refuses more commands than one pipeline may hold") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))
            var last: Queued<String>? = null

            val result = cluster.pipeline { repeat(Limits.MAX_PIPELINE_COMMANDS + 1) { last = queue(ping) } }

            result shouldBe Outcome.Failure(TOO_LARGE)
            last?.result shouldBe Outcome.Failure(TOO_LARGE)
        }

        test("does nothing for an empty batch") {
            val cluster = clusterOf(connectorOf(FakeCluster(HALVES)))

            cluster.pipeline { } shouldBe Outcome.Success(Unit)
        }

        test("fails every command of a node that is down") {
            val fake = FakeCluster(HALVES)
            val cluster = clusterOf(connectorOf(fake))
            fake.stop(B)

            val result = cluster.pipeline { queue(get(HIGH_KEY)) }

            result shouldBe Outcome.Failure(FakePeer.DOWN)
        }
    }
})
