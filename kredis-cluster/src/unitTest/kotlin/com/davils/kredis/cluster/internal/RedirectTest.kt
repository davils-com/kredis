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

package com.davils.kredis.cluster.internal

import com.davils.kredis.cluster.Slots
import com.davils.kredis.cluster.fixture.A
import com.davils.kredis.cluster.fixture.addressOf
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.Phase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val SLOT: Int = 3_999
private const val TARGET_PORT: Int = 6_381

private fun server(code: ErrorCode, text: String): ClientFailure = ClientFailure.Server(code = code, detail = text)

class RedirectTest : FunSpec({
    context("a redirect") {
        test("is read from MOVED and ASK") {
            val moved = server(ErrorCode.Moved, "MOVED $SLOT 127.0.0.1:$TARGET_PORT")
            val asked = server(ErrorCode.Ask, "ASK $SLOT 10.0.0.1:$TARGET_PORT")

            Redirect.of(moved, A) shouldBe
                Redirect(slot = SLOT, target = addressOf(TARGET_PORT), isAsk = false, failure = moved)
            Redirect.of(asked, A) shouldBe
                Redirect(slot = SLOT, target = addressOf(TARGET_PORT, "10.0.0.1"), isAsk = true, failure = asked)
            val shown = Redirect.of(moved, A)?.toString()
            shown shouldBe "Redirect(slot=$SLOT, target=127.0.0.1:$TARGET_PORT, isAsk=false)"
        }

        test("reads an endpoint without a host as the host of the node that was asked") {
            val moved = server(ErrorCode.Moved, "MOVED $SLOT :$TARGET_PORT")

            Redirect.of(moved, addressOf(1, "node-1"))?.target shouldBe addressOf(TARGET_PORT, "node-1")
        }

        test("is not read from other failures or from malformed text") {
            listOf(
                server(ErrorCode.Generic, "ERR MOVED $SLOT 127.0.0.1:$TARGET_PORT"),
                server(ErrorCode.Moved, "MOVED"),
                server(ErrorCode.Moved, "MOVED $SLOT"),
                server(ErrorCode.Moved, "MOVED $SLOT 127.0.0.1:$TARGET_PORT extra"),
                server(ErrorCode.Moved, "MOVED 16384 127.0.0.1:$TARGET_PORT"),
                server(ErrorCode.Moved, "MOVED -1 127.0.0.1:$TARGET_PORT"),
                server(ErrorCode.Moved, "MOVED x 127.0.0.1:$TARGET_PORT"),
                server(ErrorCode.Moved, "MOVED $SLOT 127.0.0.1:0"),
                server(ErrorCode.Moved, "MOVED $SLOT 127.0.0.1:65536"),
                server(ErrorCode.Moved, "MOVED $SLOT 127.0.0.1"),
                server(ErrorCode.Moved, "MOVED $SLOT bad_host!:$TARGET_PORT"),
                ClientFailure.Connection(Phase.Reply),
            ).forEach { failure ->
                Redirect.of(failure, A) shouldBe null
            }
            Redirect.isRedirect(ClientFailure.Connection(Phase.Reply)) shouldBe false
        }

        test("never throws on any text of the server") {
            checkAll(Arb.string()) { text ->
                val redirect = Redirect.of(server(ErrorCode.Moved, "MOVED $text"), A)
                (redirect == null || redirect.slot in 0 until Slots.COUNT) shouldBe true
            }
        }
    }
})
