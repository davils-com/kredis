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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.credentials.CredentialsProvider
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.bulk
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.error
import com.davils.kredis.core.fixture.get
import com.davils.kredis.fixture.fake.RecordingLogger
import com.davils.kredis.fixture.fake.ThrowingLogger
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

private const val PASSWORD: String = "s3cret"
private const val KEY: String = "key-4711"
private const val VALUE: String = "value-4711"
private const val SERVER_TEXT: String = "WRONGPASS text-4711"

class LoggingTest : FunSpec({
    context("the log of a running client").config(coroutineTestScope = true) {
        test("needs no event bus and names no key, no value and no password") {
            val logger = RecordingLogger()
            val server = ScriptedServer { command -> listOf(bulk(VALUE)).takeIf { command.first() == "GET" } }
            val client = clientOf(ScriptedTransport(server)) {
                this.logger = logger
                isPlaintextCredentialsAllowed = true
                credentials = CredentialsProvider { Credentials("app", SecretText.of(PASSWORD)) }
            }
            client.execute(get(KEY)) shouldBe Outcome.Success(VALUE)
            client.close()
            logger.messages shouldBe listOf("A connection to Redis was opened", "A client of Redis was closed")
            listOf(KEY, VALUE, PASSWORD).forEach { secret -> logger.text shouldNotContain secret }
        }

        test("names the kind of a refusal but not the text of the server") {
            val logger = RecordingLogger()
            val server = ScriptedServer { command -> listOf(error(SERVER_TEXT)).takeIf { command.first() == "HELLO" } }
            val client = clientOf(ScriptedTransport(server)) {
                this.logger = logger
                resilience { attempts = 1 }
            }
            client.connect()
            logger.messages.first() shouldBe "A connection to Redis could not be opened"
            logger.text shouldNotContain "text-4711"
        }

        test("never breaks the client when the logger throws") {
            val logger = ThrowingLogger()
            val server = ScriptedServer { command -> listOf(bulk(VALUE)).takeIf { command.first() == "GET" } }
            val client = clientOf(ScriptedTransport(server)) { this.logger = logger }
            client.execute(get(KEY)) shouldBe Outcome.Success(VALUE)
            client.close()
            logger.calls shouldBeGreaterThan 0
        }
    }
})
