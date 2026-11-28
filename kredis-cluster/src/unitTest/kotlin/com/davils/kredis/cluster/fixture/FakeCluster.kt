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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.cluster.fixture

import com.davils.kredis.cluster.Slots
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class FakeCluster(
    private val shards: List<FakeShard>,
    private val isFlat: Boolean = false,
    private val announce: (ServerAddress) -> ServerAddress = { address -> address },
) {
    private val announced = ConcurrentHashMap<Int, ServerAddress>()

    private val answered = ConcurrentHashMap<Int, ServerAddress>()

    private val migrating = ConcurrentHashMap<Int, ServerAddress>()

    private val bounced = ConcurrentHashMap.newKeySet<Int>()

    private val down = ConcurrentHashMap.newKeySet<ServerAddress>()

    private val stalled = ConcurrentHashMap<ServerAddress, Duration>()

    private val forged = ConcurrentHashMap<Int, String>()

    private val discoveries = AtomicInt(0)

    @Volatile
    var shardsReply: Reply? = null

    val shardRequests: Int get() = discoveries.load()

    fun move(slot: Int, to: ServerAddress) {
        announced[slot] = to
        answered[slot] = to
    }

    fun redirect(slot: Int, to: ServerAddress) {
        answered[slot] = to
    }

    fun migrate(slot: Int, to: ServerAddress) {
        migrating[slot] = to
    }

    fun bounce(slot: Int) {
        bounced += slot
    }

    fun forge(slot: Int, error: String) {
        forged[slot] = error
    }

    fun stop(address: ServerAddress) {
        down += address
    }

    fun start(address: ServerAddress) {
        down -= address
    }

    fun isDown(address: ServerAddress): Boolean = address in down

    fun stall(address: ServerAddress, duration: Duration) {
        stalled[address] = duration
    }

    fun unstall(address: ServerAddress) {
        stalled -= address
    }

    fun stallOf(address: ServerAddress): Duration? = stalled[address]

    fun answer(address: ServerAddress, command: Command<*>, isAsking: Boolean, isReplica: Boolean): Reply {
        if (command.name == CLUSTER) return shards()
        return keyed(address = address, command = command, isAsking = isAsking, isReplica = isReplica)
    }

    private fun keyed(address: ServerAddress, command: Command<*>, isAsking: Boolean, isReplica: Boolean): Reply {
        val key = command.keys.firstOrNull()
        val isFailing = command.name == ERROR
        if (key == null || isFailing) return WRONG_TYPE.takeIf { isFailing } ?: served(address)
        val slot = Slots.of(key)
        val owner = ownerOf(slot, address, isReplica)
        return forged[slot]?.let(Reply::Error) ?: redirectOf(owner, slot, isAsking) ?: served(address)
    }

    private fun ownerOf(slot: Int, address: ServerAddress, isReplica: Boolean): ServerAddress {
        if (!isReplica) return address
        val shard = shards.firstOrNull { candidate -> address in candidate.replicas && slot in candidate.slots }
        return shard?.primary ?: address
    }

    private fun redirectOf(address: ServerAddress, slot: Int, isAsking: Boolean): Reply? {
        val target = migrating[slot]
        val owner = answered[slot] ?: announcedOwner(slot)
        val other = primaries().firstOrNull { primary -> primary != address }
        val bounce = other?.takeIf { slot in bounced }
        val ask = target?.takeIf { owner == address && !isAsking }
        val isAccepted = isAsking && target == address
        val move = owner?.takeIf { owner != address && !isAccepted }
        val moved = (bounce ?: move)?.let { to -> Reply.Error("MOVED $slot ${announce(to)}") }
        return moved ?: ask?.let { to -> Reply.Error("ASK $slot ${announce(to)}") }
    }

    private fun served(address: ServerAddress): Reply = bulk(address.toString())

    private fun announcedOwner(slot: Int): ServerAddress? =
        announced[slot] ?: shards.firstOrNull { shard -> slot in shard.slots }?.primary

    private fun primaries(): List<ServerAddress> = shards.map(FakeShard::primary) + announced.values.distinct()

    private fun shards(): Reply {
        discoveries.incrementAndFetch()
        val owners = primaries().distinct()
        return shardsReply ?: Reply.Elements(owners.map(::shardOf))
    }

    private fun shardOf(primary: ServerAddress): Reply {
        val bounds = rangesOf(primary).flatMap { range -> listOf(range.first, range.last) }
        val replicas = shards.firstOrNull { shard -> shard.primary == primary }?.replicas.orEmpty()
        val nodes = listOf(nodeOf(primary, PRIMARY)) + replicas.map { replica -> nodeOf(replica, SECONDARY) }
        return fields(
            SLOTS to Reply.Elements(bounds.map { bound -> Reply.Integer(bound.toLong()) }),
            NODES to Reply.Elements(nodes),
        )
    }

    private fun rangesOf(primary: ServerAddress): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        val owned = (0 until Slots.COUNT).filter { slot -> announcedOwner(slot) == primary }
        owned.forEach { slot -> extend(ranges, slot) }
        return ranges
    }

    private fun extend(ranges: MutableList<IntRange>, slot: Int) {
        val last = ranges.lastOrNull()
        if (last != null && last.last + 1 == slot) {
            ranges[ranges.lastIndex] = last.first..slot
            return
        }
        ranges += slot..slot
    }

    private fun nodeOf(address: ServerAddress, role: String): Reply {
        val shown = announce(address)
        return fields(
            ID to bulk(idOf(address)),
            IP to bulk(shown.host.toString()),
            ENDPOINT to bulk(shown.host.toString()),
            PORT to Reply.Integer(shown.port.value.toLong()),
            TLS_PORT to Reply.Integer(shown.port.value.toLong() + TLS_OFFSET),
            ROLE to bulk(role),
            HEALTH to bulk(ONLINE),
        )
    }

    private fun fields(vararg pairs: Pair<String, Reply>): Reply {
        if (isFlat) return Reply.Elements(pairs.flatMap { (key, value) -> listOf(bulk(key), value) })
        return Reply.Entries(pairs.map { (key, value) -> ReplyEntry(bulk(key), value) })
    }

    private fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

    companion object {
        const val TLS_OFFSET: Int = 1_000
        const val ERROR: String = "FAIL"
        private val WRONG_TYPE: Reply = Reply.Error("WRONGTYPE Operation against a key holding the wrong kind of value")
        private const val CLUSTER: String = "CLUSTER"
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
        private const val SECONDARY: String = "replica"
        private const val ONLINE: String = "online"
    }
}
