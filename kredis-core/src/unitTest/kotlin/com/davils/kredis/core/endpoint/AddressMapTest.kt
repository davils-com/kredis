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

package com.davils.kredis.core.endpoint

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.ViolationCodes
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val INNER: String = "10.0.0.5"
private const val SECOND: String = "10.0.0.6"
private const val THIRD: String = "10.0.0.7"
private const val HOST: String = "localhost"
private const val BAD_HOST: String = "not a host"
private const val MAPPED_PORT: Int = 32_768
private const val OTHER_PORT: Int = 7_000
private const val INVALID_ENTRIES: Int = 6

private fun addressOf(host: String, port: Int = ServerAddress.DEFAULT_PORT.value): ServerAddress =
    ServerAddress(Host.parse(host), Port(port))

@OptIn(DavilsInternal::class)
private fun tableOf(configure: AddressMapBuilder.() -> Unit): AddressMapBuilder {
    val builder = AddressMapBuilder()
    builder.configure()
    return builder
}

class AddressMapTest : FunSpec({
    context("the identity") {
        test("returns every address unchanged") {
            AddressMap.Identity.map(addressOf(INNER)) shouldBe addressOf(INNER)
        }
    }

    context("an address table") {
        test("maps the addresses of its entries and nothing else") {
            val table = tableOf {
                from(INNER).to(HOST, Port(MAPPED_PORT))
                from(SECOND, Port(OTHER_PORT)).to(HOST)
            }.build()
            table.map(addressOf(INNER)) shouldBe addressOf(HOST, MAPPED_PORT)
            table.map(addressOf(SECOND, OTHER_PORT)) shouldBe addressOf(HOST)
            table.map(addressOf(SECOND)) shouldBe addressOf(SECOND)
            table.entries shouldBe mapOf(
                addressOf(INNER) to addressOf(HOST, MAPPED_PORT),
                addressOf(SECOND, OTHER_PORT) to addressOf(HOST),
            )
            table.toString() shouldBe "AddressTable(2 entries)"
        }

        test("refuses invalid hosts, the port 0, entries without a target and addresses mapped twice at once") {
            val report = tableOf {
                from(BAD_HOST).to(HOST)
                from(HOST, Port.MIN).to(BAD_HOST)
                from(INNER)
                from(SECOND).to(HOST, Port.MIN)
                from(THIRD).to(HOST)
                from(THIRD).to(HOST)
            }.validate()
            report.errors.map { violation -> violation.code } shouldBe
                List(INVALID_ENTRIES) { ViolationCodes.INVALID_ADDRESS_MAP }
            report.errors.map { violation -> violation.path.toString() } shouldBe
                listOf("mappings[0]", "mappings[1]", "mappings[1]", "mappings[2]", "mappings[3]", "mappings")
        }

        test("cannot be changed once it was built") {
            val origins = mutableListOf<AddressMapBuilder.Origin>()
            val builder = tableOf {
                val started = from(INNER)
                started.to(HOST)
                origins += started
            }
            builder.build()
            shouldThrow<IllegalStateException> { origins.single().to(HOST) }
            shouldThrow<IllegalStateException> { builder.from(SECOND) }
            origins.single().toString() shouldBe "Origin"
        }
    }
})
