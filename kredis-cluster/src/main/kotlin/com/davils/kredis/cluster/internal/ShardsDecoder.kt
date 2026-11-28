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

package com.davils.kredis.cluster.internal

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kredis.cluster.Slots
import com.davils.kredis.cluster.topology.Node
import com.davils.kredis.cluster.topology.Shard
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Fields
import com.davils.kredis.core.reply.Reply
import java.util.BitSet

internal object ShardsDecoder {
    const val MAX_NODES: Int = 1_024

    private const val SLOTS: String = "slots"
    private const val NODES: String = "nodes"
    private const val ID: String = "id"
    private const val IP: String = "ip"
    private const val ENDPOINT: String = "endpoint"
    private const val PORT: String = "port"
    private const val TLS_PORT: String = "tls-port"
    private const val ROLE: String = "role"
    private const val HEALTH: String = "health"
    private const val PRIMARY: String = "master"
    private const val ONLINE: String = "online"
    private const val UNKNOWN_ENDPOINT: String = "?"
    private const val REJECTED: String = "CLUSTER SHARDS did not answer with complete shards within the limits"

    fun command(isTls: Boolean): Command<Topology> = command(
        name = "CLUSTER",
        decoder = Decoder { reply -> decoded(reply, isTls) },
        safety = Safety.ReadOnly,
        subcommand = "SHARDS",
    )

    private fun decoded(reply: Reply, isTls: Boolean): DecodeResult<Topology> {
        val listed = Decoders.itemsOf(reply).orEmpty()
        val claimed = BitSet(Slots.COUNT)
        val shards = listed.map { shard -> shardsOf(shard, isTls, claimed) }
        val parsed = shards.filterNotNull()
        val topology = Topology(parsed.flatten())
        val isListed = reply is Reply.Elements || reply is Reply.Members
        val isComplete = isListed && parsed.size == shards.size && topology.nodes.size <= MAX_NODES
        if (!isComplete) return DecodeResult.Rejected(REJECTED)
        return Decoders.decoded(topology)
    }

    private fun shardsOf(reply: Reply, isTls: Boolean, claimed: BitSet): List<Shard>? {
        val fields = Fields.of(reply).orEmpty()
        val slots = fields[SLOTS]?.let { found -> slotsOf(found, claimed) }
        val nodes = fields[NODES]?.let(Decoders::itemsOf)?.let { listed -> nodesOf(listed, isTls) }
        if (slots == null || nodes == null) return null
        return shardOf(slots, nodes)
    }

    private fun shardOf(slots: List<IntRange>, nodes: List<Node>): List<Shard>? {
        val primary = nodes.firstOrNull(Node::isPrimary)
        val replicas = nodes.filterNot(Node::isPrimary)
        val shard = primary?.let { found -> listOf(Shard(slots = slots, primary = found, replicas = replicas)) }
        return shard ?: emptyList<Shard>().takeIf { slots.isEmpty() }
    }

    private fun nodesOf(listed: List<Reply>, isTls: Boolean): List<Node>? {
        val nodes = listed.mapNotNull { node -> nodeOf(node, isTls) }
        return nodes.takeIf { read -> read.size == listed.size }
    }

    private fun slotsOf(reply: Reply, claimed: BitSet): List<IntRange>? {
        val listed = Decoders.itemsOf(reply) ?: return null
        val bounds = listed.mapNotNull(Fields::integerOf).filter { bound -> bound in 0 until Slots.COUNT }
        val ranges = bounds.chunked(2) { pair -> pair.first().toInt()..pair.last().toInt() }
        val isComplete = bounds.size == listed.size && bounds.size % 2 == 0
        val isClaimed = isComplete && ranges.none(IntRange::isEmpty) && ranges.all { range -> claim(claimed, range) }
        return ranges.takeIf { isClaimed }
    }

    private fun claim(claimed: BitSet, range: IntRange): Boolean {
        val isTaken = claimed.nextSetBit(range.first) in range
        claimed.set(range.first, range.last + 1)
        return !isTaken
    }

    private fun nodeOf(reply: Reply, isTls: Boolean): Node? {
        val fields = Fields.of(reply).orEmpty()
        val id = fields[ID]?.let(Fields::textOf)
        val address = addressOf(fields, isTls)
        val role = fields[ROLE]?.let(Fields::textOf)
        if (id == null || address == null || role == null) return null
        val health = fields[HEALTH]?.let(Fields::textOf)
        return Node(
            id = id,
            address = address,
            announced = address,
            isPrimary = role == PRIMARY,
            isHealthy = health == ONLINE,
        )
    }

    private fun addressOf(fields: Map<String, Reply>, isTls: Boolean): ServerAddress? {
        val endpoint = fields[ENDPOINT]?.let(Fields::textOf)
        val announced = endpoint?.takeUnless { text -> text.isBlank() || text == UNKNOWN_ENDPOINT }
        val host = (announced ?: fields[IP]?.let(Fields::textOf))?.let(Host::parseOrNull)
        val port = portOf(fields, isTls)
        if (host == null || port == null) return null
        return ServerAddress(host, port)
    }

    private fun portOf(fields: Map<String, Reply>, isTls: Boolean): Port? {
        val field = TLS_PORT.takeIf { isTls } ?: PORT
        val number = fields[field]?.let(Fields::integerOf)
        val valid = number?.takeIf { port -> port in 1..Port.MAX.value }
        return valid?.let { port -> Port(port.toInt()) }
    }
}
