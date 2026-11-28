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

package com.davils.kredis.core.failure

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.ClientBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.seconds

private const val HIDDEN: String = "never-shown"

class ClientFailureTest : FunSpec({
    context("error codes") {
        test("are read from the first word of an error") {
            ErrorCode.of("WRONGTYPE Operation") shouldBe ErrorCode.WrongType
            ErrorCode.of("MOVED 1 a:1") shouldBe ErrorCode.Moved
            ErrorCode.of("ERR") shouldBe ErrorCode.Generic
            ErrorCode.of("") shouldBe ErrorCode.Unknown
            ErrorCode.of(" x") shouldBe ErrorCode.Unknown
            ErrorCode.of("CUSTOM x") shouldBe ErrorCode.Unknown
        }

        test("classify what trying again does") {
            ErrorCode.Loading.classification shouldBe FailureClass.Transient
            ErrorCode.WrongType.classification shouldBe FailureClass.Permanent
            Phase.Write.classification shouldBe FailureClass.Uncertain
        }
    }

    context("failures") {
        test("never show the text of the server") {
            val failures = listOf(
                ClientFailure.Server(code = ErrorCode.Generic, diagnostic = HIDDEN, detail = HIDDEN),
                ClientFailure.Connection(Phase.Reply, HIDDEN),
                ClientFailure.Tls(HIDDEN),
                ClientFailure.Protocol(HIDDEN),
                ClientFailure.Decode(command = "GET", diagnostic = HIDDEN),
            )
            failures.forEach { failure ->
                failure.toString() shouldNotContain HIDDEN
                failure.message shouldNotContain HIDDEN
            }
        }

        test("explain themselves in a sentence of their own") {
            val messages = listOf(
                ClientFailure.Timeout(1.seconds, Phase.Reply),
                ClientFailure.Rejected(RejectionKind.CircuitOpen),
                ClientFailure.Unsupported(UnsupportedReason.BlockingCommand),
                ClientFailure.Invalid(ClientBuilder().validate()),
                ClientFailure.Unavailable(UnavailableReason.NoPrimary),
                ClientFailure.Closed,
            ).map(ClientFailure::message)
            messages shouldBe listOf(
                "A limit of time of the client ran out",
                "The call was refused before it reached the server",
                "The call cannot be served",
                "The input of the call is invalid",
                "No server could be found to serve the call",
                "The client was closed",
            )
        }

        test("of the server match the start of their message whether or not the diagnostics are on") {
            val missing = ClientFailure.Server(code = ErrorCode.Generic, detail = "ERR Function not found")
            val shown = ClientFailure.Server(
                code = ErrorCode.Generic,
                diagnostic = "shown",
                detail = "ERR function NOT found",
            )
            missing.hasMessage("Function not found") shouldBe true
            shown.hasMessage("function not") shouldBe true
            missing.hasMessage("ERR Function") shouldBe false
            missing.hasMessage("Library not found") shouldBe false
            ClientFailure.Server(ErrorCode.Generic).hasMessage("Function") shouldBe false
            ClientFailure.Server(code = ErrorCode.Generic, detail = "ERR").hasMessage("") shouldBe true
        }

        test("classify themselves") {
            ClientFailure.Server(ErrorCode.Loading).classification shouldBe FailureClass.Transient
            ClientFailure.Connection(Phase.Connect).classification shouldBe FailureClass.Transient
            ClientFailure.Timeout(1.seconds, Phase.Reply).classification shouldBe FailureClass.Uncertain
            ClientFailure.Rejected(RejectionKind.Saturated).classification shouldBe FailureClass.Transient
            ClientFailure.Tls().classification shouldBe FailureClass.Permanent
            ClientFailure.Protocol().classification shouldBe FailureClass.Uncertain
            ClientFailure.Decode("GET").classification shouldBe FailureClass.Permanent
            ClientFailure.Unsupported(UnsupportedReason.TooLarge).classification shouldBe FailureClass.Permanent
            ClientFailure.Unavailable(UnavailableReason.SlotUnserved).classification shouldBe FailureClass.Transient
            ClientFailure.Closed.classification shouldBe FailureClass.Permanent
        }

        test("are equal by content") {
            ClientFailure.Server(ErrorCode.Ask) shouldBe ClientFailure.Server(ErrorCode.Ask)
            ClientFailure.Connection(Phase.Write).hashCode() shouldBe ClientFailure.Connection(Phase.Write).hashCode()
            ClientFailure.Timeout(1.seconds, Phase.Reply) shouldBe ClientFailure.Timeout(1.seconds, Phase.Reply)
            ClientFailure.Rejected(RejectionKind.RateLimited).toString() shouldBe "Rejected(kind=RateLimited)"
            ClientFailure.Tls().hashCode() shouldBe ClientFailure.Tls().hashCode()
            ClientFailure.Protocol() shouldBe ClientFailure.Protocol()
            ClientFailure.Decode("A").hashCode() shouldBe ClientFailure.Decode("A").hashCode()
            ClientFailure.Unsupported(UnsupportedReason.NoReplica).toString() shouldBe "Unsupported(reason=NoReplica)"
            ClientFailure.Unavailable(UnavailableReason.NoPrimary).toString() shouldBe "Unavailable(reason=NoPrimary)"
            ClientFailure.Closed.toString() shouldBe "Closed"
        }
    }
})
