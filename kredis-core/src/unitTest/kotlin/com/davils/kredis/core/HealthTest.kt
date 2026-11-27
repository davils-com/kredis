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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kredis.core.fixture.FixedClock
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.fixture.pki.TestPki
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days

class HealthTest : FunSpec({
    context("the health of a client with a client certificate").config(coroutineTestScope = true) {
        test("degrades two weeks before the certificate expires and is down once it expired") {
            val pki = TestPki.shared()
            val identity = pki.client("app")
            val expiry = identity.certificate.notAfter
            val context = pki.context(identity)
            val healthy = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false, isPlain = false) {
                tls { this.context = context }
                telemetry { clock = FixedClock(expiry - 30.days) }
            }
            healthy.check().status shouldBe HealthStatus.Up
            val expiring = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false, isPlain = false) {
                tls { this.context = context }
                telemetry { clock = FixedClock(expiry - 1.days) }
            }
            expiring.check().status shouldBe HealthStatus.Degraded
            val expired = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false, isPlain = false) {
                tls { this.context = context }
                telemetry { clock = FixedClock(expiry + 1.days) }
            }
            expired.check().status shouldBe HealthStatus.Down
        }

        test("knows no expiry without a client certificate and judges by the earliest of several") {
            val pki = TestPki.shared()
            val anonymous = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false, isPlain = false) {
                tls { context = pki.context() }
            }
            anonymous.check().status shouldBe HealthStatus.Up
            val first = pki.client("first")
            val second = pki.client("second")
            val earliest = minOf(a = first.certificate.notAfter, b = second.certificate.notAfter)
            val both = pki.context { identities = listOf(second, first, second) }
            val expiring = clientOf(ScriptedTransport(ScriptedServer()), isTimed = false, isPlain = false) {
                tls { context = both }
                telemetry { clock = FixedClock(earliest - 1.days) }
            }
            expiring.check().status shouldBe HealthStatus.Degraded
        }
    }
})
