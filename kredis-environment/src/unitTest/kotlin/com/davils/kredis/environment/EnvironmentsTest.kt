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

package com.davils.kredis.environment

import com.davils.knot.environment.environment
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.Limits
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.redis
import com.davils.kredis.fixture.pki.TestPki
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher

private const val SECRET: String = "s3cr%40t"
private const val DATABASE: Int = 2
private const val PORT: Int = 6380
private const val URL: String = "REDIS_URL"
private const val HOST: String = "REDIS_HOST"
private const val PORT_NAME: String = "REDIS_PORT"
private const val DATABASE_NAME: String = "REDIS_DATABASE"
private const val PROTOCOL_NAME: String = "REDIS_PROTOCOL"
private const val MAX_URL: Int = 2_048
private const val SAMPLE: String = "redis://u:p@h:1/2"

private suspend fun configured(
    variables: Map<String, String>,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    configure: ClientBuilder.() -> Unit = {},
): ClientConfiguration = coroutineScope {
    val owner = CoroutineScope(coroutineContext + Job())
    val client = redis(owner, dispatcher) {
        environment(environment { variables(variables) })
        configure()
    }
    client.close()
    owner.cancel()
    client.configuration
}

class EnvironmentsTest : FunSpec({
    context("a client from the environment") {
        test("reads the whole address from a redis URL") {
            val configuration = configured(
                mapOf(URL to "redis://app:$SECRET@cache.example.com:$PORT/$DATABASE"),
                configure = { isPlaintextCredentialsAllowed = true },
            )
            configuration.endpoint.address.toString() shouldBe "cache.example.com:$PORT"
            configuration.endpoint.database shouldBe DATABASE
            configuration.tls.isDisabled shouldBe true
            configuration.credentials?.run { credentials().username } shouldBe "app"
            configuration.toString() shouldNotContain SECRET
        }

        test("lets the variables of the parts win over the URL") {
            val variables = mapOf(
                URL to "redis://other:1/1",
                HOST to "10.0.0.5",
                PORT_NAME to "$PORT",
                DATABASE_NAME to "$DATABASE",
                PROTOCOL_NAME to "2",
                "REDIS_CLIENT_NAME" to "worker-1",
            )
            val configuration = configured(variables)
            configuration.endpoint.address.toString() shouldBe "10.0.0.5:$PORT"
            configuration.protocol shouldBe Protocol.Resp2
            configuration.connection.clientName shouldBe "worker-1"
        }

        test("leaves TLS to the application for a rediss URL") {
            val pki = TestPki.shared()
            val configuration = configured(
                mapOf(URL to "rediss://cache:6379", "REDIS_PASSWORD" to "x"),
                configure = { tls { context = pki.context() } },
            )
            configuration.tls.isEnabled shouldBe true
            configuration.credentials?.run { credentials().username } shouldBe null
        }

        test("reads the parts without a URL and leaves the rest to the builder") {
            val pki = TestPki.shared()
            val configuration = configured(
                mapOf(HOST to "cache", "REDIS_USERNAME" to "app"),
                configure = { tls { context = pki.context() } },
            )
            configuration.endpoint.address.toString() shouldBe "cache:6379"
            configuration.credentials shouldBe null
            configuration.tls.isEnabled shouldBe true
        }

        test("reads the variables of the process unless given others") {
            val dispatcher = StandardTestDispatcher()
            val pki = TestPki.shared()
            coroutineScope {
                val owner = CoroutineScope(coroutineContext + Job())
                val client = redis(owner, dispatcher) {
                    environment()
                    tls { context = pki.context() }
                }
                client.configuration.endpoint.database shouldBe 0
                client.close()
                owner.cancel()
            }
        }

        test("refuses malformed variables without showing them") {
            val refused = shouldThrow<ValidationException> { configured(mapOf(URL to "http://$SECRET")) }
            refused.message shouldNotContain SECRET
            shouldThrow<ValidationException> { configured(mapOf(PORT_NAME to "0")) }
            shouldThrow<ValidationException> { configured(mapOf(PROTOCOL_NAME to "4")) }
            shouldThrow<ValidationException> { configured(mapOf(DATABASE_NAME to "-1")) }
            shouldThrow<ValidationException> { configured(mapOf(PORT_NAME to "65536")) }
            shouldThrow<ValidationException> { configured(mapOf(HOST to "h".repeat(Limits.MAX_HOST_LENGTH + 1))) }
            shouldThrow<ValidationException> { configured(mapOf(URL to "redis://" + "h".repeat(MAX_URL))) }
        }
    }

    context("URLs") {
        test("are read in every allowed shape and refused in every other") {
            Urls.parseOrNull("redis://localhost") shouldBe Url(
                isSecured = false,
                host = "localhost",
                port = null,
                database = null,
                username = null,
                password = null,
            )
            Urls.parseOrNull("rediss://[::1]:6379/0")?.host shouldBe "::1"
            Urls.parseOrNull("redis://:pw@h")?.password shouldBe "pw"
            Urls.parseOrNull("redis://u@h")?.username shouldBe "u"
            listOf(
                "redis://",
                "redis://h:0",
                "redis://h:x",
                "redis://h:65536",
                "redis://h/x",
                "redis://h/99999999",
                "redis://h?db=1",
                "redis://h#x",
                "redis://bad host",
                "redis://u:%zz@h",
                "redis://u:%4@h",
                "redis://u:%+4@h",
                "redis://%zz@h",
                "tcp://h",
            ).forEach { text -> Urls.parseOrNull(text) shouldBe null }
            val url = Urls.parseOrNull(SAMPLE).shouldNotBeNull()
            val same = Urls.parseOrNull(SAMPLE).shouldNotBeNull()
            url shouldBe same
            url.hashCode() shouldBe same.hashCode()
            listOf(
                "rediss://u:p@h:1/2",
                "redis://u:p@g:1/2",
                "redis://u:p@h:3/2",
                "redis://u:p@h:1/3",
                "redis://v:p@h:1/2",
                "redis://u:q@h:1/2",
            ).forEach { other -> url shouldNotBe Urls.parseOrNull(other) }
            url shouldNotBe SAMPLE
            val bare = Urls.parseOrNull("redis://h").shouldNotBeNull()
            bare.toString() shouldBe "Url(secured=false, port=default, database=default)"
            val secret = Urls.parseOrNull("redis://u:$SECRET@h").shouldNotBeNull()
            secret.toString() shouldNotContain SECRET
            secret.password shouldBe "s3cr@t"
        }

        test("never throw on hostile text") {
            checkAll(Arb.string()) { text -> Urls.parseOrNull("redis://$text") }
        }
    }

    context("the settings") {
        test("describe every variable and mask the secrets") {
            val names = ClientSettings.describe().map { description -> description.name }
            names shouldBe listOf(
                "REDIS_URL",
                "REDIS_HOST",
                "REDIS_PORT",
                "REDIS_DATABASE",
                "REDIS_USERNAME",
                "REDIS_PASSWORD",
                "REDIS_PROTOCOL",
                "REDIS_CLIENT_NAME",
            )
            ClientSettings.describe().count { description -> description.isSecret } shouldBe 2
        }
    }
})
