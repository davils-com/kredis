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
import com.davils.kredis.cluster.fixture.addressOf
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Shard
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.io.bytestring.encodeToByteString

private const val PORT: Long = 7_000
private const val TLS_PORT: Long = 8_000
private const val FIRST_SLOT: Long = 0
private const val SPLIT_END: Long = 99
private const val SPLIT_START: Long = 200
private const val LAST_SLOT: Long = 16_383
private const val LOWEST_BOUND: Int = -2
private const val HIGHEST_BOUND: Int = 16_400
private const val MOST_BOUNDS: Int = 8
private const val COPIES: Int = 524_288
private const val SHARDS: Int = 7
private const val ID: String = "n1"
private const val HOST: String = "10.0.0.1"
private const val FALLBACK: String = "10.0.0.9"
private const val OTHER_HOST: String = "10.0.0.2"
private const val PRIMARY: String = "master"
private const val REPLICA: String = "replica"
private const val SLOTS: String = "slots"
private const val NODES: String = "nodes"

private val FULL: Reply = slots(listOf(FIRST_SLOT, LAST_SLOT))

private fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

private fun entries(vararg pairs: Pair<String, Reply>): Reply = entriesOf(pairs.toList())

private fun entriesOf(pairs: List<Pair<String, Reply>>): Reply =
    Reply.Entries(pairs.map { (key, value) -> ReplyEntry(key = bulk(key), value = value) })

private fun node(
    role: String? = PRIMARY,
    endpoint: String? = HOST,
    health: String? = "online",
    port: Reply = Reply.Integer(PORT),
): Reply {
    val fields = listOfNotNull(
        "id" to bulk(ID),
        "ip" to bulk(FALLBACK),
        endpoint?.let { found -> "endpoint" to bulk(found) },
        "port" to port,
        "tls-port" to Reply.Integer(TLS_PORT),
        role?.let { found -> "role" to bulk(found) },
        health?.let { found -> "health" to bulk(found) },
    )
    return entriesOf(fields)
}

private fun slots(bounds: List<Long>): Reply = Reply.Elements(bounds.map(Reply::Integer))

private fun shard(slots: Reply, nodes: List<Reply> = listOf(node())): Reply =
    entries(SLOTS to slots, NODES to Reply.Elements(nodes))

private fun answer(vararg shards: Reply): Reply = Reply.Elements(shards.toList())

private fun decoded(reply: Reply, isTls: Boolean = false): DecodeResult<Topology> {
    val command = ShardsDecoder.command(isTls)
    return command.decoder.decode(reply)
}

private fun nodeOf(isPrimary: Boolean, isHealthy: Boolean): Node = Node(
    id = ID,
    address = addressOf(PORT.toInt(), HOST),
    announced = addressOf(PORT.toInt(), HOST),
    isPrimary = isPrimary,
    isHealthy = isHealthy,
)

class ShardsDecoderTest : FunSpec({
    context("CLUSTER SHARDS") {
        test("is sent as a subcommand of CLUSTER") {
            ShardsDecoder.command(isTls = false).label shouldBe "CLUSTER SHARDS"
        }

        test("is decoded into shards with their primary and replicas") {
            val bounds = slots(listOf(FIRST_SLOT, SPLIT_END, SPLIT_START, LAST_SLOT))
            val reply = answer(shard(bounds, listOf(node(), node(role = REPLICA, health = "loading"))))

            val topology = (decoded(reply) as DecodeResult.Decoded).value

            val ranges = listOf(FIRST_SLOT.toInt()..SPLIT_END.toInt(), SPLIT_START.toInt()..LAST_SLOT.toInt())
            val expected = Shard(
                slots = ranges,
                primary = nodeOf(isPrimary = true, isHealthy = true),
                replicas = listOf(nodeOf(isPrimary = false, isHealthy = false)),
            )
            topology shouldBe Topology(listOf(expected))
        }

        test("takes the IP address of a node without an endpoint and the port of TLS when asked to") {
            val reply = answer(shard(FULL, listOf(node(endpoint = "?"))))

            val topology = (decoded(reply, isTls = true) as DecodeResult.Decoded).value

            topology.nodes.single().address shouldBe addressOf(TLS_PORT.toInt(), FALLBACK)
        }

        test("takes the IP address of a node without an endpoint and counts a node without health as unhealthy") {
            val nodes = listOf(node(endpoint = ""), node(role = REPLICA, endpoint = null, health = null))
            val reply = answer(shard(FULL, nodes))

            val topology = (decoded(reply) as DecodeResult.Decoded).value

            topology.nodes.map { found -> found.address } shouldBe List(2) { addressOf(PORT.toInt(), FALLBACK) }
            topology.nodes.map { found -> found.isHealthy } shouldBe listOf(true, false)
        }

        test("skips a shard without slots and without a primary") {
            val reply = answer(shard(slots(emptyList()), listOf(node(role = REPLICA))))

            (decoded(reply) as DecodeResult.Decoded).value shouldBe Topology.EMPTY
        }

        test("refuses answers that are incomplete or out of range") {
            listOf(
                Reply.Status("OK"),
                answer(bulk("shard")),
                answer(entries(SLOTS to FULL)),
                answer(entries(NODES to Reply.Elements(listOf(node())))),
                answer(shard(FULL, listOf(node(role = REPLICA)))),
                answer(shard(slots(listOf(FIRST_SLOT)))),
                answer(shard(slots(listOf(FIRST_SLOT, LAST_SLOT + 1)))),
                answer(shard(slots(listOf(SPLIT_START, SPLIT_END)))),
                answer(shard(Reply.Elements(listOf(bulk("0"), bulk("1"))))),
                answer(shard(Reply.Nil)),
                answer(shard(FULL, listOf(node(port = Reply.Integer(0))))),
                answer(shard(FULL, listOf(node(port = Reply.Nil)))),
                answer(shard(FULL, listOf(node(role = null)))),
                answer(shard(FULL, listOf(node(endpoint = "bad host!")))),
                answer(shard(FULL, listOf(bulk("node")))),
                answer(shard(FULL, listOf(entries("id" to bulk(ID))))),
                answer(entries(SLOTS to FULL, NODES to bulk("none"))),
                answer(Reply.Entries(listOf(ReplyEntry(key = Reply.Integer(1), value = bulk("x"))))),
            ).forEach { reply ->
                decoded(reply).shouldBeInstanceOf<DecodeResult.Rejected>()
            }
        }

        test("refuses more nodes than its limit") {
            val nodes = List(ShardsDecoder.MAX_NODES) { node(role = REPLICA) } + listOf(node())

            decoded(answer(shard(FULL, nodes))).shouldBeInstanceOf<DecodeResult.Rejected>()
            decoded(answer(shard(FULL, nodes.drop(1)))).shouldBeInstanceOf<DecodeResult.Decoded<Topology>>()
        }

        test("refuses a slot named twice, in one shard or across shards") {
            val second = node(endpoint = OTHER_HOST)
            listOf(
                answer(shard(slots(listOf(FIRST_SLOT, LAST_SLOT, FIRST_SLOT, LAST_SLOT)))),
                answer(shard(slots(listOf(FIRST_SLOT, SPLIT_START, SPLIT_END, LAST_SLOT)))),
                answer(shard(FULL), shard(slots(listOf(SPLIT_START, SPLIT_START)), listOf(second))),
                answer(shard(slots(listOf(FIRST_SLOT, SPLIT_END))), shard(slots(listOf(SPLIT_END, LAST_SLOT)))),
            ).forEach { reply -> decoded(reply).shouldBeInstanceOf<DecodeResult.Rejected>() }
            val halves = answer(
                shard(slots(listOf(FIRST_SLOT, SPLIT_END))),
                shard(slots(listOf(SPLIT_END + 1, LAST_SLOT)), listOf(second)),
            )
            decoded(halves).shouldBeInstanceOf<DecodeResult.Decoded<Topology>>()
        }

        test("reads every slot as a range of its own and refuses one range more") {
            val single = (FIRST_SLOT..LAST_SLOT).flatMap { slot -> listOf(slot, slot) }

            val every = decoded(answer(shard(slots(single)))).shouldBeInstanceOf<DecodeResult.Decoded<Topology>>()
            val shard = every.value.shards.single()
            shard.slots.size shouldBe Slots.COUNT
            shard.toString() shouldBe
                "Shard(16384 slots, primary=Node(n1, 10.0.0.1:7000, primary, healthy), 0 replicas)"
            val oneMore = answer(shard(slots(single + listOf(LAST_SLOT, LAST_SLOT))))
            decoded(oneMore).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("refuses half a million copies of every slot at once") {
            val copies = List(COPIES) { listOf(FIRST_SLOT, LAST_SLOT) }.flatten()
            val bombs = List(SHARDS) { index -> shard(slots(copies), listOf(node(endpoint = "10.0.1.$index"))) }

            decoded(Reply.Elements(bombs)).shouldBeInstanceOf<DecodeResult.Rejected>()
        }

        test("never throws on adversarial slot bounds") {
            val bound = Arb.int(LOWEST_BOUND..HIGHEST_BOUND).map(Int::toLong)
            checkAll(Arb.list(bound, 0..MOST_BOUNDS)) { bounds ->
                val result = decoded(answer(shard(slots(bounds))))

                (result is DecodeResult.Decoded || result is DecodeResult.Rejected) shouldBe true
            }
        }

        test("never decodes a slot owned twice") {
            val bound = Arb.int(LOWEST_BOUND..HIGHEST_BOUND).map(Int::toLong)
            checkAll(Arb.list(bound, 0..MOST_BOUNDS), Arb.list(bound, 0..MOST_BOUNDS)) { first, second ->
                val reply = answer(shard(slots(first)), shard(slots(second), listOf(node(endpoint = OTHER_HOST))))
                val topology = (decoded(reply) as? DecodeResult.Decoded)?.value ?: Topology.EMPTY
                val owned = topology.shards.flatMap { shard -> shard.slots.flatten() }
                owned.size shouldBe owned.toSet().size
            }
        }
    }
})
