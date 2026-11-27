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

package com.davils.kredis.sentinel.internal

import com.davils.kredis.core.Limits
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import com.davils.kredis.sentinel.fixture.MASTER
import com.davils.kredis.sentinel.fixture.P
import com.davils.kredis.sentinel.fixture.R
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString

private const val MAX_LISTED: Int = 1_024
private const val MOST_PARTS: Int = 3
private const val LINKED: String = "ok"
private const val HOST: String = "host"
private const val BAD_HOST: String = "bad host!"
private const val IP: String = "ip"
private const val PORT: String = "port"
private const val FLAGS: String = "flags"
private const val LINK: String = "master-link-status"

private val PRIMARY_HOST: String = P.host.toString()
private val PRIMARY_PORT: String = P.port.value.toString()
private val REPLICA_HOST: String = R.host.toString()
private val REPLICA_PORT: String = R.port.value.toString()

private fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

private fun pair(host: String, port: String): Reply = Reply.Elements(listOf(bulk(host), bulk(port)))

private fun fieldsOf(fields: List<Pair<String, String>>): Reply =
    Reply.Elements(fields.flatMap { (key, value) -> listOf(bulk(key), bulk(value)) })

private fun node(host: String = PRIMARY_HOST, port: String = PRIMARY_PORT): Reply =
    fieldsOf(listOf(IP to host, PORT to port))

private fun replica(flags: String? = "slave", link: String = LINKED): Reply {
    val fields = listOfNotNull(IP to REPLICA_HOST, PORT to REPLICA_PORT, flags?.let { found -> FLAGS to found })
    return fieldsOf(fields + listOf(LINK to link))
}

private fun <T> decoded(command: Command<T>, reply: Reply): DecodeResult<T> = command.decoder.decode(reply)

class SentinelCommandsTest : FunSpec({
    context("the commands") {
        test("carry the name of the primary as one argument") {
            val command = SentinelCommands.primaryOf("my master")

            command.label shouldBe "SENTINEL GET-MASTER-ADDR-BY-NAME"
            command.arguments.map { argument -> argument.bytes.decodeToString() } shouldBe listOf("my master")
            SentinelCommands.peersOf(MASTER).label shouldBe "SENTINEL SENTINELS"
            SentinelCommands.replicasOf(MASTER).label shouldBe "SENTINEL REPLICAS"
        }
    }

    context("the address of the primary") {
        test("is read from a host and a port, and is null for an unknown primary") {
            val primaryOf = SentinelCommands.primaryOf(MASTER)

            decoded(primaryOf, pair(host = PRIMARY_HOST, port = PRIMARY_PORT)) shouldBe DecodeResult.Decoded(P)
            decoded(primaryOf, Reply.Nil) shouldBe DecodeResult.Decoded(null)
        }

        test("is refused when it is malformed") {
            listOf(
                Reply.Status(LINKED),
                Reply.Elements(listOf(bulk(HOST))),
                Reply.Elements(listOf(bulk(HOST), bulk("1"), bulk("2"))),
                Reply.Members(listOf(bulk(HOST))),
                pair(host = BAD_HOST, port = "1"),
                pair(host = HOST, port = "0"),
                pair(host = HOST, port = "65536"),
                pair(host = HOST, port = PORT),
                Reply.Elements(listOf(Reply.Integer(1), bulk("1"))),
            ).forEach { reply ->
                decoded(SentinelCommands.primaryOf(MASTER), reply).shouldBeInstanceOf<DecodeResult.Rejected>()
            }
        }

        test("never throws on adversarial answers") {
            checkAll(Arb.list(Arb.string(), 0..MOST_PARTS)) { parts ->
                val result = decoded(SentinelCommands.primaryOf(MASTER), Reply.Elements(parts.map(::bulk)))

                (result is DecodeResult.Decoded || result is DecodeResult.Rejected) shouldBe true
            }
        }
    }

    context("the other sentinels and the replicas") {
        test("are read from their fields, skipping what is incomplete") {
            val listed = listOf(
                node(),
                node(port = "x"),
                node(port = "0"),
                node(host = BAD_HOST),
                fieldsOf(listOf(IP to HOST)),
                fieldsOf(listOf(PORT to "1")),
                bulk("broken"),
                Reply.Elements(emptyList()),
            )

            val peers = decoded(SentinelCommands.peersOf(MASTER), Reply.Elements(listed))

            peers shouldBe DecodeResult.Decoded(listOf(P))
        }

        test("keep only replicas that are linked and not failing") {
            val replicas = Reply.Elements(
                listOf(
                    replica(),
                    replica(flags = "s_down,slave"),
                    replica(link = "err"),
                    node(host = REPLICA_HOST),
                    replica(flags = null),
                ),
            )

            decoded(SentinelCommands.replicasOf(MASTER), replicas) shouldBe DecodeResult.Decoded(listOf(R, R))
            val refused = decoded(SentinelCommands.replicasOf(MASTER), Reply.Entries(emptyList()))
            refused.shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("are cut to the limits") {
            val many = Reply.Elements(List(Limits.MAX_REPLICAS + 1) { replica() })
            val tooMany = Reply.Elements(List(MAX_LISTED + 1) { replica() })

            val kept = decoded(SentinelCommands.replicasOf(MASTER), many) as DecodeResult.Decoded

            kept.value.size shouldBe Limits.MAX_REPLICAS
            decoded(SentinelCommands.replicasOf(MASTER), tooMany).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("accept the maps of RESP3") {
            val entries = Reply.Entries(
                listOf(
                    ReplyEntry(key = bulk(IP), value = bulk(PRIMARY_HOST)),
                    ReplyEntry(key = bulk(PORT), value = bulk(PRIMARY_PORT)),
                ),
            )

            val peers = decoded(SentinelCommands.peersOf(MASTER), Reply.Elements(listOf(entries)))

            peers shouldBe DecodeResult.Decoded(listOf(P))
        }
    }

    context("the role") {
        test("is the first element of ROLE") {
            val role = decoded(SentinelCommands.role, Reply.Elements(listOf(bulk("master"))))

            role shouldBe DecodeResult.Decoded("master")
            decoded(SentinelCommands.role, Reply.Elements(emptyList())).shouldBeInstanceOf<DecodeResult.Rejected>()
            decoded(SentinelCommands.role, Reply.Nil).shouldBeInstanceOf<DecodeResult.Rejected>()
        }
    }
})
