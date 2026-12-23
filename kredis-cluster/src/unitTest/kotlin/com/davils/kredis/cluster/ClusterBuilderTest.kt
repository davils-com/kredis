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

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.konnect.core.port.Port
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.kheck.Logger
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.B
import com.davils.kredis.cluster.fixture.HOST
import com.davils.kredis.cluster.fixture.addressOf
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.endpoint.AddressMapBuilder
import com.davils.kredis.core.endpoint.AddressTable
import com.davils.kredis.core.replica.ReadFrom
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import com.davils.kredis.core.ViolationCodes as CoreViolationCodes

private const val DEFAULT_PORT: Int = 6379
private const val OTHER_PORT: Int = 6380
private const val ENTRIES: Int = 2
private const val INVALID_ENTRIES: Int = 6
private const val BAD_HOST: String = "bad host!"
private const val INNER: String = "10.0.0.1"
private const val LOCALHOST: String = "localhost"
private const val FIRST: String = "node-1"
private const val SECOND: String = "node-2"
private const val THIRD: String = "node-3"

private fun codesOf(configure: ClusterBuilder.() -> Unit): List<ViolationCode> {
    val builder = ClusterBuilder()
    builder.configure()
    val refused = shouldThrow<ValidationException> { builder.build() }
    return refused.report.errors.map { violation -> violation.code }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ClusterBuilderTest : FunSpec({
    context("the configuration").config(coroutineTestScope = true) {
        test("has defaults") {
            val builder = ClusterBuilder()
            builder.seed(HOST)

            val configuration = builder.build()

            configuration.name shouldBe ClusterBuilder.DEFAULT_NAME
            configuration.seeds shouldBe listOf(addressOf(DEFAULT_PORT))
            configuration.refreshInterval shouldBe ClusterBuilder.DEFAULT_REFRESH_INTERVAL
            configuration.minRefreshInterval shouldBe ClusterBuilder.DEFAULT_MIN_REFRESH_INTERVAL
            configuration.refreshTimeout shouldBe ClusterBuilder.DEFAULT_REFRESH_TIMEOUT
            configuration.maxRedirects shouldBe ClusterBuilder.DEFAULT_MAX_REDIRECTS
            configuration.readFrom shouldBe ReadFrom.Primary
            configuration.addressMap shouldBe AddressMap.Identity
            configuration.meters shouldBe null
            configuration.events shouldBe null
            configuration.toString() shouldBe "ClusterConfiguration(name=cluster, seeds=1, refreshInterval=30s, " +
                "minRefreshInterval=1s, refreshTimeout=10s, maxRedirects=5, readFrom=Primary, meters=false, " +
                "events=false)"
        }

        test("takes every option at its limits") {
            val builder = ClusterBuilder()
            builder.name = "a".repeat(ClusterBuilder.MAX_NAME_LENGTH)
            repeat(ClusterBuilder.MAX_SEEDS) { index -> builder.seed(HOST, Port(index + 1)) }
            builder.refreshInterval = 1.minutes
            builder.minRefreshInterval = 1.minutes
            builder.refreshTimeout = 1.milliseconds
            builder.maxRedirects = ClusterBuilder.MAX_REDIRECTS
            builder.readFrom = ReadFrom.Replica
            builder.meters = meterRegistry()
            builder.events = testEventBus(backgroundScope)
            builder.node { name = "ignored" }

            val configuration = builder.build()

            configuration.seeds.size shouldBe ClusterBuilder.MAX_SEEDS
            configuration.maxRedirects shouldBe ClusterBuilder.MAX_REDIRECTS
            configuration.toString() shouldBe "ClusterConfiguration(name=${builder.name}, seeds=64, " +
                "refreshInterval=1m, minRefreshInterval=1m, refreshTimeout=1ms, maxRedirects=16, readFrom=Replica, " +
                "meters=true, events=true)"
            val unbounced = ClusterBuilder()
            unbounced.seed(HOST)
            unbounced.minRefreshInterval = Duration.ZERO
            unbounced.build().minRefreshInterval shouldBe Duration.ZERO
        }

        test("refuses every invalid option at once") {
            codesOf {
                name = "Cluster!"
                seed(BAD_HOST)
                seed(HOST, Port.MIN)
                refreshInterval = Duration.ZERO
                refreshTimeout = Duration.ZERO
                maxRedirects = 0
            } shouldBe listOf(
                ViolationCodes.INVALID_NAME,
                ViolationCodes.INVALID_SEED,
                ViolationCodes.INVALID_SEED,
                ViolationCodes.INVALID_DURATION,
                ViolationCodes.INVALID_DURATION,
                ViolationCodes.INVALID_DURATION,
                ViolationCodes.INVALID_REDIRECTS,
            )
        }

        test("refuses options just beyond their limits") {
            codesOf { name = "a".repeat(ClusterBuilder.MAX_NAME_LENGTH + 1) } shouldBe
                listOf(ViolationCodes.INVALID_NAME, ViolationCodes.MISSING_SEEDS)
            codesOf { repeat(ClusterBuilder.MAX_SEEDS + 1) { index -> seed(HOST, Port(index + 1)) } } shouldBe
                listOf(ViolationCodes.MISSING_SEEDS)
            codesOf {
                seed(HOST)
                seed(HOST)
                refreshInterval = Duration.INFINITE
                maxRedirects = ClusterBuilder.MAX_REDIRECTS + 1
            } shouldBe listOf(
                ViolationCodes.INVALID_SEED,
                ViolationCodes.INVALID_DURATION,
                ViolationCodes.INVALID_REDIRECTS,
            )
            codesOf {
                seed(HOST)
                refreshInterval = 1.seconds
                minRefreshInterval = 1.seconds + 1.milliseconds
                refreshTimeout = Duration.INFINITE
            } shouldBe listOf(ViolationCodes.INVALID_DURATION, ViolationCodes.INVALID_DURATION)
            codesOf {
                seed(HOST)
                minRefreshInterval = -1.milliseconds
            } shouldBe listOf(ViolationCodes.INVALID_DURATION)
        }

        test("cannot be changed once it was built") {
            val builder = ClusterBuilder()
            builder.seed(HOST)
            builder.build()

            shouldThrow<IllegalStateException> { builder.name = "other" }
            shouldThrow<IllegalStateException> { builder.seed(HOST) }
            shouldThrow<IllegalStateException> { builder.node { } }
            shouldThrow<IllegalStateException> { builder.refreshInterval = 1.minutes }
            shouldThrow<IllegalStateException> { builder.maxRedirects = 1 }
            shouldThrow<IllegalStateException> { builder.readFrom = ReadFrom.Replica }
            shouldThrow<IllegalStateException> { builder.addressMap = AddressMap.Identity }
            shouldThrow<IllegalStateException> { builder.meters = null }
            shouldThrow<IllegalStateException> { builder.events = null }
            shouldThrow<IllegalStateException> { builder.logger = Logger.None }
            shouldThrow<IllegalStateException> { builder.failures = null }
        }
    }

    context("the address map") {
        test("maps the addresses of its entries and nothing else") {
            val builder = ClusterBuilder()
            builder.seed(HOST)
            builder.addressMap {
                from(INNER, Port(DEFAULT_PORT)).to(HOST, A.port)
                from(SECOND).to(HOST, B.port)
            }

            val map = builder.build().addressMap as AddressTable

            map.map(addressOf(DEFAULT_PORT, INNER)) shouldBe A
            map.map(addressOf(DEFAULT_PORT, SECOND)) shouldBe B
            map.map(addressOf(OTHER_PORT, INNER)) shouldBe addressOf(OTHER_PORT, INNER)
            map.entries.size shouldBe ENTRIES
            map.toString() shouldBe "AddressTable(2 entries)"
        }

        test("maps to the default port unless another one is named") {
            val builder = ClusterBuilder()
            builder.seed(HOST)
            builder.addressMap { from(FIRST, A.port).to(LOCALHOST) }
            val map = builder.build().addressMap

            map.map(addressOf(A.port.value, FIRST)) shouldBe addressOf(DEFAULT_PORT, LOCALHOST)
        }

        test("refuses invalid entries, entries without a target and addresses mapped twice at once") {
            codesOf {
                seed(HOST)
                addressMap {
                    from(BAD_HOST).to(HOST)
                    from(HOST, Port.MIN).to(BAD_HOST)
                    from(FIRST)
                    from(SECOND).to(HOST, Port.MIN)
                    from(THIRD).to(HOST)
                    from(THIRD).to(HOST)
                }
            } shouldBe List(INVALID_ENTRIES) { CoreViolationCodes.INVALID_ADDRESS_MAP }
        }

        test("cannot be changed once it was built") {
            val builder = ClusterBuilder()
            builder.seed(HOST)
            val origins = mutableListOf<AddressMapBuilder.Origin>()
            builder.addressMap {
                val started = from(FIRST)
                started.to(HOST)
                origins += started
            }
            builder.build()

            shouldThrow<IllegalStateException> { origins.single().to(HOST) }
            origins.single().toString() shouldBe "Origin"
        }
    }

    context("a cluster built from the configuration").config(coroutineTestScope = true) {
        test("fails when the client of a node is invalid") {
            shouldThrow<ValidationException> {
                cluster(backgroundScope, UnconfinedTestDispatcher(testScheduler)) { seed(HOST, A.port) }
            }
        }

        test("fails when its own description is invalid") {
            shouldThrow<ValidationException> { cluster(backgroundScope, UnconfinedTestDispatcher(testScheduler)) { } }
        }
    }
})
