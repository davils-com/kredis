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

package com.davils.kredis.sentinel.fixture

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.core.reply.ReplyEntry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.ConcurrentHashMap

internal class FakeWorld(
    @Volatile var primary: ServerAddress,
    @Volatile var replicas: List<ServerAddress> = emptyList(),
    @Volatile var peers: List<ServerAddress> = emptyList(),
) {
    private val down = ConcurrentHashMap.newKeySet<ServerAddress>()

    private val unaware = ConcurrentHashMap.newKeySet<ServerAddress>()

    private val demoted = ConcurrentHashMap.newKeySet<ServerAddress>()

    private val announced = ConcurrentHashMap<ServerAddress, ServerAddress>()

    private val refusing = ConcurrentHashMap.newKeySet<ServerAddress>()

    private val masquerading = ConcurrentHashMap.newKeySet<ServerAddress>()

    private val listedPeers = ConcurrentHashMap<ServerAddress, List<ServerAddress>>()

    @Volatile
    var isListing: Boolean = true

    @Volatile
    var subscriptionRefusal: ClientFailure? = null

    val switches: MutableSharedFlow<String> = MutableSharedFlow(extraBufferCapacity = CAPACITY)

    fun stop(address: ServerAddress) {
        down += address
    }

    fun start(address: ServerAddress) {
        down -= address
    }

    fun isDown(address: ServerAddress): Boolean = address in down

    fun forget(sentinel: ServerAddress) {
        unaware += sentinel
    }

    fun announce(sentinel: ServerAddress, address: ServerAddress) {
        announced[sentinel] = address
    }

    fun masquerade(address: ServerAddress) {
        masquerading += address
    }

    fun listPeers(sentinel: ServerAddress, listed: List<ServerAddress>) {
        listedPeers[sentinel] = listed
    }

    fun refuseWrites(address: ServerAddress) {
        refusing += address
    }

    fun demote(address: ServerAddress) {
        demoted += address
    }

    fun failover(to: ServerAddress) {
        demoted += primary
        demoted -= to
        primary = to
    }

    fun sentinelAnswer(sentinel: ServerAddress, command: Command<*>): Reply {
        val subcommand = command.subcommand
        if (subcommand == PRIMARY_OF) return primaryAnswer(sentinel)
        return listedAnswer(subcommand, sentinel)
    }

    private fun listedAnswer(subcommand: String?, sentinel: ServerAddress): Reply {
        if (!isListing) return UNLISTED
        val named = listedPeers[sentinel] ?: peers
        val listed = named.map { peer -> nodeOf(peer, emptyList()) }.takeIf { subcommand == PEERS }
        val linked = listOf(FLAGS to SLAVE, LINK to "ok")
        return Reply.Elements(listed ?: replicas.map { replica -> nodeOf(replica, linked) })
    }

    fun dataAnswer(address: ServerAddress, command: Command<*>): Reply {
        if (command.name == ROLE) return Reply.Elements(listOf(bulk(roleOf(address))))
        val isRefusing = address in demoted || address in refusing
        return REFUSED.takeIf { isRefusing && command.name == WRITE } ?: bulk(address.toString())
    }

    private fun roleOf(address: ServerAddress): String {
        val isListed = address in replicas && address != primary && address !in masquerading
        val isReplica = address in demoted || isListed
        return SLAVE.takeIf { isReplica } ?: MASTER
    }

    private fun primaryAnswer(sentinel: ServerAddress): Reply {
        if (sentinel in unaware) return Reply.Nil
        val address = announced[sentinel] ?: primary
        return Reply.Elements(listOf(bulk(address.host.toString()), bulk(address.port.value.toString())))
    }

    private fun nodeOf(address: ServerAddress, extra: List<Pair<String, String>>): Reply {
        val fields = listOf(IP to address.host.toString(), PORT to address.port.value.toString()) + extra
        return Reply.Entries(fields.map { (key, value) -> ReplyEntry(key = bulk(key), value = bulk(value)) })
    }

    private fun bulk(text: String): Reply = Reply.Bulk(text.encodeToByteString())

    companion object {
        const val WRITE: String = "SET"
        const val ROLE: String = "ROLE"
        private const val CAPACITY: Int = 16
        private val UNLISTED: Reply = Reply.Error("ERR no such list")
        private val REFUSED: Reply = Reply.Error("READONLY You can't write against a replica.")
        private const val PRIMARY_OF: String = "GET-MASTER-ADDR-BY-NAME"
        private const val PEERS: String = "SENTINELS"
        private const val MASTER: String = "master"
        private const val SLAVE: String = "slave"
        private const val IP: String = "ip"
        private const val PORT: String = "port"
        private const val FLAGS: String = "flags"
        private const val LINK: String = "master-link-status"
    }
}
