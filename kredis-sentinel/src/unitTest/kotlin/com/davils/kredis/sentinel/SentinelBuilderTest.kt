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

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.konnect.core.port.Port
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.kheck.Logger
import com.davils.kredis.core.endpoint.AddressMap
import com.davils.kredis.core.endpoint.AddressMapBuilder
import com.davils.kredis.core.endpoint.AddressTable
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.fixture.HOST
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.addressOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import com.davils.kredis.core.ViolationCodes as CoreViolationCodes

private const val DEFAULT_SENTINEL_PORT: Int = 26_379
private const val BAD_HOST: String = "bad host!"
private const val OTHER: String = "other"
private const val INVALID_ENTRIES: Int = 6

private fun codesOf(configure: SentinelBuilder.() -> Unit): List<ViolationCode> {
    val builder = SentinelBuilder()
    builder.configure()
    val refused = shouldThrow<ValidationException> { builder.build() }
    return refused.report.errors.map { violation -> violation.code }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SentinelBuilderTest : FunSpec({
    context("the configuration").config(coroutineTestScope = true) {
        test("has defaults") {
            val builder = SentinelBuilder()
            builder.sentinel(HOST)

            val configuration = builder.build()

            configuration.name shouldBe SentinelBuilder.DEFAULT_NAME
            configuration.master shouldBe SentinelBuilder.DEFAULT_MASTER
            configuration.sentinels shouldBe listOf(addressOf(DEFAULT_SENTINEL_PORT))
            SentinelBuilder.DEFAULT_PORT.value shouldBe DEFAULT_SENTINEL_PORT
            configuration.refreshInterval shouldBe SentinelBuilder.DEFAULT_REFRESH_INTERVAL
            configuration.readFrom shouldBe ReadFrom.Primary
            configuration.addressMap shouldBe AddressMap.Identity
            configuration.meters shouldBe null
            configuration.events shouldBe null
            configuration.toString() shouldBe "SentinelConfiguration(name=sentinel, sentinels=1, " +
                "refreshInterval=30s, readFrom=Primary, meters=false, events=false)"
        }

        test("takes every option at its limits") {
            val builder = SentinelBuilder()
            builder.name = "a".repeat(SentinelBuilder.MAX_NAME_LENGTH)
            builder.master = "m".repeat(SentinelBuilder.MAX_MASTER_LENGTH)
            repeat(SentinelBuilder.MAX_SENTINELS) { index -> builder.sentinel(HOST, Port(index + 1)) }
            builder.refreshInterval = 1.minutes
            builder.readFrom = ReadFrom.Replica
            builder.meters = meterRegistry()
            builder.events = testEventBus(backgroundScope)
            builder.node { name = OTHER }
            builder.sentinelNode { name = OTHER }
            builder.addressMap { from(OTHER).to(HOST, P.port) }

            val configuration = builder.build()

            configuration.sentinels.size shouldBe SentinelBuilder.MAX_SENTINELS
            configuration.addressMap.map(addressOf(port = P.port.value, host = OTHER)) shouldBe P
            configuration.toString() shouldBe "SentinelConfiguration(name=${builder.name}, sentinels=16, " +
                "refreshInterval=1m, readFrom=Replica, meters=true, events=true)"
        }

        test("refuses every invalid option at once") {
            codesOf {
                name = "Sentinel!"
                master = "my master"
                sentinel(BAD_HOST)
                sentinel(HOST, Port.MIN)
                refreshInterval = Duration.ZERO
                addressMap { from(BAD_HOST).to(HOST) }
            } shouldBe listOf(
                CoreViolationCodes.INVALID_ADDRESS_MAP,
                ViolationCodes.INVALID_NAME,
                ViolationCodes.INVALID_MASTER,
                ViolationCodes.INVALID_SENTINEL,
                ViolationCodes.INVALID_SENTINEL,
                ViolationCodes.INVALID_DURATION,
            )
        }

        test("refuses options just beyond their limits") {
            codesOf {
                name = "a".repeat(SentinelBuilder.MAX_NAME_LENGTH + 1)
                master = "m".repeat(SentinelBuilder.MAX_MASTER_LENGTH + 1)
            } shouldBe listOf(
                ViolationCodes.INVALID_NAME,
                ViolationCodes.INVALID_MASTER,
                ViolationCodes.MISSING_SENTINELS,
            )
            codesOf {
                master = ""
                repeat(SentinelBuilder.MAX_SENTINELS + 1) { index -> sentinel(HOST, Port(index + 1)) }
            } shouldBe listOf(ViolationCodes.INVALID_MASTER, ViolationCodes.MISSING_SENTINELS)
            codesOf {
                sentinel(HOST)
                sentinel(HOST)
                refreshInterval = Duration.INFINITE
            } shouldBe listOf(ViolationCodes.INVALID_SENTINEL, ViolationCodes.INVALID_DURATION)
            codesOf {
                master = "m\u00e4ster"
                sentinel(HOST)
            } shouldBe listOf(ViolationCodes.INVALID_MASTER)
        }

        test("cannot be changed once it was built") {
            val builder = SentinelBuilder()
            builder.sentinel(HOST)
            val origins = mutableListOf<AddressMapBuilder.Origin>()
            builder.addressMap {
                val started = from(OTHER)
                started.to(HOST)
                origins += started
            }
            builder.build()

            shouldThrow<IllegalStateException> { builder.name = OTHER }
            shouldThrow<IllegalStateException> { builder.master = OTHER }
            shouldThrow<IllegalStateException> { builder.sentinel(HOST) }
            shouldThrow<IllegalStateException> { builder.node { } }
            shouldThrow<IllegalStateException> { builder.sentinelNode { } }
            shouldThrow<IllegalStateException> { builder.refreshInterval = 1.minutes }
            shouldThrow<IllegalStateException> { builder.readFrom = ReadFrom.Replica }
            shouldThrow<IllegalStateException> { builder.addressMap = AddressMap.Identity }
            shouldThrow<IllegalStateException> { builder.meters = null }
            shouldThrow<IllegalStateException> { builder.events = null }
            shouldThrow<IllegalStateException> { builder.logger = Logger.None }
            shouldThrow<IllegalStateException> { builder.failures = null }
            shouldThrow<IllegalStateException> { origins.single().to(HOST) }
            origins.single().toString() shouldBe "Origin"
        }
    }

    context("the address map") {
        test("refuses invalid entries, entries without a target and addresses mapped twice at once") {
            codesOf {
                sentinel(HOST)
                addressMap {
                    from(BAD_HOST).to(HOST)
                    from(HOST, Port.MIN).to(BAD_HOST)
                    from("node-1")
                    from("node-2").to(HOST, Port.MIN)
                    from(OTHER).to(HOST)
                    from(OTHER).to(HOST)
                }
            } shouldBe List(INVALID_ENTRIES) { CoreViolationCodes.INVALID_ADDRESS_MAP }
        }

        test("shows how many entries it has") {
            val builder = SentinelBuilder()
            builder.sentinel(HOST)
            builder.addressMap { from(OTHER).to(HOST) }

            val map = builder.build().addressMap

            map.toString() shouldBe "AddressTable(1 entries)"
            map.map(P) shouldBe P
            val table = map as? AddressTable
            table?.entries.orEmpty().size shouldBe 1
        }
    }

    context("a client built from the configuration").config(coroutineTestScope = true) {
        test("fails when the client of a sentinel is invalid") {
            shouldThrow<ValidationException> {
                sentinel(backgroundScope, UnconfinedTestDispatcher(testScheduler)) { sentinel(HOST) }
            }
        }

        test("fails when its own description is invalid") {
            shouldThrow<ValidationException> { sentinel(backgroundScope, UnconfinedTestDispatcher(testScheduler)) { } }
        }
    }
})
