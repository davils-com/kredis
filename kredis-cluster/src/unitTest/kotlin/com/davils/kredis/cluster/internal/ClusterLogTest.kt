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

package com.davils.kredis.cluster.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.cluster.ClusterEvent
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.core.Reporter
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.fake.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "orders"
private const val SLOT: Int = 7

class ClusterLogTest : FunSpec({
    context("the log") {
        test("writes every event on its level with a constant message and its fields") {
            val logger = RecordingLogger()
            val log = ClusterLog(Reporter(root = logger, failures = null, component = "cluster", name = NAME))
            listOf(
                ClusterEvent.Refreshed(cluster = NAME, shards = 2, nodes = 3),
                ClusterEvent.RefreshFailed(NAME, ClientFailure.Closed),
                ClusterEvent.Moved(cluster = NAME, slot = SLOT, node = A),
                ClusterEvent.RedirectRefused(NAME, SLOT),
                ClusterEvent.RedirectsExhausted(NAME, SLOT),
                ClusterEvent.Closed(NAME),
            ).forEach(log::write)
            logger.records.map { record -> record.toString() } shouldBe listOf(
                "Debug kredis.cluster: The topology of a Redis cluster was read {cluster=orders, shards=2, nodes=3}",
                "Warn kredis.cluster: The topology of a Redis cluster could not be read " +
                    "{cluster=orders, failure=Closed}",
                "Debug kredis.cluster: A slot of a Redis cluster moved to another node " +
                    "{cluster=orders, slot=7, node=127.0.0.1:7000}",
                "Warn kredis.cluster: A redirect to a node outside the known topology was refused " +
                    "{cluster=orders, slot=7}",
                "Warn kredis.cluster: A command was redirected too often and gave up {cluster=orders, slot=7}",
                "Info kredis.cluster: A client of a Redis cluster was closed {cluster=orders}",
            )
        }
    }
})
