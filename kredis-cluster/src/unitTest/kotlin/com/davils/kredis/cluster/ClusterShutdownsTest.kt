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

import com.davils.knot.shutdown.shutdown
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher

class ClusterShutdownsTest : FunSpec({
    context("the shutdown of a cluster") {
        test("drains and closes it under names of its own") {
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val nodes = cluster(owner, StandardTestDispatcher()) {
                    seed("localhost")
                    node { tls { isDisabled = true } }
                }
                val report = shutdown(this) { redis(nodes) }.initiate()
                report.isClean shouldBe true
                report.tasks.map { task -> task.name.value } shouldBe
                    listOf("redis-cluster-drain", "redis-cluster-close")
                nodes.isClosed shouldBe true
                owner.cancel()
            }
        }
    }
})
