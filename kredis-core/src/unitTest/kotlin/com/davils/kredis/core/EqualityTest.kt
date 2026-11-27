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

import com.davils.konnect.core.port.Port
import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.core.command.Argument
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.command
import com.davils.kredis.core.credentials.Credentials
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.FailureClass
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.failure.RejectionKind
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.failure.UnsupportedReason
import com.davils.kredis.core.fixture.checkEquality
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.core.telemetry.ClientEvent
import com.davils.kredis.core.tracking.Invalidation
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds

private const val STANDALONE: String = "standalone"
private const val MASTER: String = "master"
private const val BY_PARTS: String = "are equal by their parts"
private const val CLIENT: String = "orders"
private const val OTHER: String = "other"
private const val NODE: String = "node:1"
private val FAILURE: ClientFailure = ClientFailure.Closed
private val SECRET: SecretText = SecretText.of("secret")

@OptIn(DavilsInternal::class)
class EqualityTest : FunSpec({
    context("the failures") {
        test(BY_PARTS) {
            checkEquality(
                { ClientFailure.Server(code = ErrorCode.Ask, diagnostic = "d", detail = "x") },
                ClientFailure.Server(code = ErrorCode.Moved, diagnostic = "d", detail = "x"),
                ClientFailure.Server(code = ErrorCode.Ask, diagnostic = null, detail = "x"),
                ClientFailure.Server(code = ErrorCode.Ask, diagnostic = "d", detail = "y"),
            )
            checkEquality(
                { ClientFailure.Connection(Phase.Write, "d") },
                ClientFailure.Connection(Phase.Reply, "d"),
                ClientFailure.Connection(Phase.Write),
            )
            checkEquality(
                { ClientFailure.Timeout(1.seconds, Phase.Reply) },
                ClientFailure.Timeout(2.seconds, Phase.Reply),
                ClientFailure.Timeout(1.seconds, Phase.Connect),
            )
            checkEquality(
                { ClientFailure.Rejected(RejectionKind.Saturated) },
                ClientFailure.Rejected(RejectionKind.CircuitOpen),
            )
            checkEquality({ ClientFailure.Tls("d") }, ClientFailure.Tls())
            checkEquality({ ClientFailure.Protocol("d") }, ClientFailure.Protocol())
            checkEquality(
                { ClientFailure.Decode(command = "A", diagnostic = "d") },
                ClientFailure.Decode(command = "B", diagnostic = "d"),
                ClientFailure.Decode(command = "A"),
            )
            checkEquality(
                { ClientFailure.Unsupported(UnsupportedReason.TooLarge) },
                ClientFailure.Unsupported(UnsupportedReason.CrossSlot),
            )
            checkEquality(
                { ClientFailure.Unavailable(UnavailableReason.NoPrimary) },
                ClientFailure.Unavailable(UnavailableReason.SlotUnserved),
            )
            val builder = ClientBuilder()
            builder.name = "Bad Name"
            val report = builder.validate()
            checkEquality({ ClientFailure.Invalid(report) }, ClientFailure.Invalid(ClientBuilder().validate()))
            ClientFailure.Invalid(report).classification shouldBe FailureClass.Permanent
        }
    }

    context("the replies") {
        test(BY_PARTS) {
            checkEquality({ Reply.Status("a") }, Reply.Status("b"))
            checkEquality({ Reply.Error("a") }, Reply.Error("b"))
            checkEquality({ Reply.Integer(1) }, Reply.Integer(2))
            checkEquality({ Reply.Bulk("a".encodeToByteString()) }, Reply.Bulk("b".encodeToByteString()))
            checkEquality(
                { Reply.Verbatim(format = "txt", text = "a") },
                Reply.Verbatim(format = "mkd", text = "a"),
                Reply.Verbatim(format = "txt", text = "b"),
            )
            checkEquality({ Reply.Bool(true) }, Reply.Bool(false))
            checkEquality({ Reply.Decimal(1.0) }, Reply.Decimal(2.0))
            checkEquality({ Reply.BigNumber("1") }, Reply.BigNumber("2"))
            checkEquality({ Reply.Elements(listOf(Reply.Nil)) }, Reply.Elements(emptyList()))
            checkEquality({ Reply.Members(listOf(Reply.Nil)) }, Reply.Members(emptyList()))
            checkEquality({ Reply.Push(listOf(Reply.Nil)) }, Reply.Push(emptyList()))
            val entry = ReplyEntry(key = Reply.Nil, value = Reply.Nil)
            checkEquality(
                { ReplyEntry(key = Reply.Nil, value = Reply.Nil) },
                ReplyEntry(key = Reply.Integer(1), value = Reply.Nil),
                ReplyEntry(key = Reply.Nil, value = Reply.Integer(1)),
            )
            checkEquality({ Reply.Entries(listOf(entry)) }, Reply.Entries(emptyList()))
            checkEquality({ DecodeResult.Decoded(1) }, DecodeResult.Decoded(2))
            checkEquality({ DecodeResult.Rejected("a") }, DecodeResult.Rejected("b"))
        }
    }

    context("the values of the client") {
        test(BY_PARTS) {
            checkEquality(
                { ServerInfo(version = "8", mode = STANDALONE, role = MASTER, protocol = Protocol.Resp3) },
                ServerInfo(version = "7", mode = STANDALONE, role = MASTER, protocol = Protocol.Resp3),
                ServerInfo(version = "8", mode = "cluster", role = MASTER, protocol = Protocol.Resp3),
                ServerInfo(version = "8", mode = STANDALONE, role = "replica", protocol = Protocol.Resp3),
                ServerInfo(version = "8", mode = STANDALONE, role = MASTER, protocol = Protocol.Resp2),
            )
            checkEquality({ Credentials("a", SECRET) }, Credentials("b", SECRET), Credentials("a", SecretText.of("x")))
            checkEquality(
                { ServerAddress(Host.parse("a"), Port(1)) },
                ServerAddress(Host.parse("b"), Port(1)),
                ServerAddress(Host.parse("a"), Port(2)),
            )
            checkEquality({ Host.Literal(checkNotNull(IpAddress.parseOrNull("::1"))) }, Host.parse("127.0.0.1"))
            checkEquality({ Host.parse("a") }, Host.parse("b"))
            val pop = command("BLPOP", Decoders.unit)
            checkEquality(
                { BlockingCommand(pop, 1.seconds) },
                BlockingCommand(command("BLPOP", Decoders.unit), 1.seconds),
                BlockingCommand(pop, 2.seconds),
            )
            checkEquality({ TransactionResult.Committed(1) }, TransactionResult.Committed(2))
            checkEquality({ TransactionResult.Failed(FAILURE) }, TransactionResult.Failed(ClientFailure.Tls()))
            checkEquality({ Invalidation.Changed(listOf(Key.of("a"))) }, Invalidation.Changed(emptyList()))
            Invalidation.Everything.toString() shouldBe "Everything"
            TransactionResult.Aborted.toString() shouldBe "Aborted"
        }

        test("are equal and hash alike when an optional part is absent") {
            checkEquality({ Credentials(null, SECRET) }, Credentials("a", SECRET))
            checkEquality({ TransactionResult.Committed(null) }, TransactionResult.Committed(1))
            checkEquality({ DecodeResult.Decoded(null) }, DecodeResult.Decoded(1))
            checkEquality({ ClientFailure.Protocol(null) }, ClientFailure.Protocol("d"))
        }
    }

    context("the arguments of a command") {
        test("are equal by their kind and their bytes") {
            checkEquality(
                { Argument.KeyArgument(Key.of("a")) },
                Argument.KeyArgument(Key.of("b")),
                Argument.Plain("a".encodeToByteString()),
            )
            checkEquality(
                { Argument.Plain("a".encodeToByteString()) },
                Argument.Plain("b".encodeToByteString()),
                Argument.KeyArgument(Key.of("a")),
            )
        }
    }

    context("the events") {
        test(BY_PARTS) {
            checkEquality(
                { ClientEvent.Connected(client = CLIENT, node = NODE, connection = 1, isDowngraded = false) },
                ClientEvent.Connected(client = OTHER, node = NODE, connection = 1, isDowngraded = false),
                ClientEvent.Connected(client = CLIENT, node = OTHER, connection = 1, isDowngraded = false),
                ClientEvent.Connected(client = CLIENT, node = NODE, connection = 2, isDowngraded = false),
                ClientEvent.Connected(client = CLIENT, node = NODE, connection = 1, isDowngraded = true),
            )
            checkEquality(
                { ClientEvent.ConnectFailed(client = CLIENT, node = NODE, failure = FAILURE) },
                ClientEvent.ConnectFailed(client = OTHER, node = NODE, failure = FAILURE),
                ClientEvent.ConnectFailed(client = CLIENT, node = OTHER, failure = FAILURE),
                ClientEvent.ConnectFailed(client = CLIENT, node = NODE, failure = ClientFailure.Tls()),
            )
            checkEquality(
                { ClientEvent.ConnectionLost(client = CLIENT, node = NODE, connection = 1, failure = FAILURE) },
                ClientEvent.ConnectionLost(client = OTHER, node = NODE, connection = 1, failure = FAILURE),
                ClientEvent.ConnectionLost(client = CLIENT, node = OTHER, connection = 1, failure = FAILURE),
                ClientEvent.ConnectionLost(client = CLIENT, node = NODE, connection = 2, failure = FAILURE),
                ClientEvent.ConnectionLost(client = CLIENT, node = NODE, connection = 1, failure = ClientFailure.Tls()),
            )
            checkEquality(
                { ClientEvent.ReplyOrphaned(CLIENT, 1) },
                ClientEvent.ReplyOrphaned(OTHER, 1),
                ClientEvent.ReplyOrphaned(CLIENT, 2),
            )
            checkEquality(
                { ClientEvent.Reauthenticated(CLIENT, 1) },
                ClientEvent.Reauthenticated(OTHER, 1),
                ClientEvent.Reauthenticated(CLIENT, 2),
            )
            checkEquality(
                { ClientEvent.ReauthenticationFailed(client = CLIENT, node = NODE, connection = 1, failure = FAILURE) },
                ClientEvent.ReauthenticationFailed(client = OTHER, node = NODE, connection = 1, failure = FAILURE),
                ClientEvent.ReauthenticationFailed(client = CLIENT, node = OTHER, connection = 1, failure = FAILURE),
                ClientEvent.ReauthenticationFailed(client = CLIENT, node = NODE, connection = 2, failure = FAILURE),
                ClientEvent.ReauthenticationFailed(
                    client = CLIENT,
                    node = NODE,
                    connection = 1,
                    failure = ClientFailure.Tls(),
                ),
            )
            checkEquality(
                { ClientEvent.ReplicaChanged(client = CLIENT, node = NODE, isServing = true) },
                ClientEvent.ReplicaChanged(client = OTHER, node = NODE, isServing = true),
                ClientEvent.ReplicaChanged(client = CLIENT, node = OTHER, isServing = true),
                ClientEvent.ReplicaChanged(client = CLIENT, node = NODE, isServing = false),
            )
            checkEquality({ ClientEvent.Closed(CLIENT) }, ClientEvent.Closed(OTHER))
        }
    }
})
