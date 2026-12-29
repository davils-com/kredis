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

package com.davils.kredis.fixture.server

import kotlinx.coroutines.withTimeoutOrNull
import org.testcontainers.containers.Network
import org.testcontainers.lifecycle.Startables
import kotlin.time.Duration

public class SentinelServers private constructor(
    public val data: Map<String, RedisServer>,
    public val sentinels: Map<String, RedisServer>,
) : AutoCloseable {
    public val nodes: Map<String, RedisServer> get() = data + sentinels

    public val primaryAlias: String
        get() {
            val answer = sentinels.values.first().cli(SENTINEL, "GET-MASTER-ADDR-BY-NAME", MASTER)
            return answer.lineSequence().first()
        }

    public val primary: RedisServer get() = data.getValue(primaryAlias)

    public val replica: RedisServer get() = data.entries.first { (alias, _) -> alias != primaryAlias }.value

    public suspend fun failover() {
        val previous = primaryAlias
        val answers = mutableSetOf<String>()
        val moved = withTimeoutOrNull(Readiness.TIMEOUT) {
            Readiness.awaitUntil(Duration.INFINITE) { hasMoved(previous, answers) }
        }
        checkNotNull(moved) { "The sentinels kept $previous as the primary and answered $answers" }
        awaitHealthy()
    }

    public suspend fun awaitHealthy() {
        Readiness.awaitUntil { isHealthy() }
    }

    override fun close() {
        nodes.values.forEach(RedisServer::close)
    }

    override fun toString(): String = "SentinelServers(${data.size} nodes, ${sentinels.size} sentinels)"

    private fun hasMoved(previous: String, answers: MutableSet<String>): Boolean {
        if (primaryAlias != previous) return true
        answers += sentinels.values.first().cli(SENTINEL, "FAILOVER", MASTER)
        return false
    }

    private fun isHealthy(): Boolean {
        val replication = replica.cli("INFO", "replication")
        val isLinked = "master_link_status:up" in replication && "master_host:$primaryAlias" in replication
        return isLinked && sentinels.values.all(::isWatching)
    }

    private fun isWatching(sentinel: RedisServer): Boolean {
        val replicas = sentinel.cli(SENTINEL, "REPLICAS", MASTER)
        val peers = sentinel.cli(SENTINEL, "SENTINELS", MASTER)
        val quorum = sentinel.cli(SENTINEL, "CKQUORUM", MASTER)
        val isReplicaKnown = replicas.lineSequence().any { line -> line == aliasOf(replica) }
        val peerCount = peers.lineSequence().count { line -> line.startsWith(PREFIX) }
        return isReplicaKnown && quorum.startsWith("OK") && peerCount == SENTINELS - 1 && "s_down" !in replicas
    }

    private fun aliasOf(server: RedisServer): String = data.entries.first { (_, node) -> node == server }.key

    public companion object {
        public const val MASTER: String = "mymaster"
        public const val FIRST: String = "sentinel-primary"
        public const val SECOND: String = "sentinel-replica"
        public const val PREFIX: String = "sentinel-"
        public const val SENTINELS: Int = 3

        private const val SENTINEL: String = "SENTINEL"
        private const val PORT_FLAG: String = "--port"
        private const val CONFIGURATION: String = "/data/sentinel.conf"
        private const val SYNCED: String = ".*MASTER <-> REPLICA sync: Finished with success.*"
        private const val MONITORING: String = ".*\\+monitor master.*"

        public suspend fun started(): SentinelServers {
            val network = Network.newNetwork()
            val primary = dataOf(FIRST, network, emptyList())
            primary.start()
            val replica = dataOf(SECOND, network, listOf("--replicaof", FIRST, "${RedisContainer.PORT}"))
            val aliases = List(SENTINELS) { index -> "$PREFIX${index + 1}" }
            val sentinels = aliases.map { alias -> sentinelOf(alias, network) }
            Startables.deepStart(listOf(replica) + sentinels).join()
            val servers = SentinelServers(
                data = mapOf(FIRST to RedisServer(primary), SECOND to RedisServer(replica)),
                sentinels = aliases.zip(sentinels.map(::RedisServer)).toMap(),
            )
            servers.awaitHealthy()
            return servers
        }

        private fun dataOf(alias: String, network: Network, replication: List<String>): RedisContainer = RedisContainer(
            arguments = listOf(PORT_FLAG, "${RedisContainer.PORT}", "--replica-announce-ip", alias) + replication,
            network = network,
            alias = alias,
            ready = SYNCED.takeIf { replication.isNotEmpty() } ?: RedisContainer.READY,
        )

        private fun sentinelOf(alias: String, network: Network): RedisContainer {
            val configuration = listOf(
                "port ${RedisContainer.PORT}",
                "sentinel resolve-hostnames yes",
                "sentinel announce-hostnames yes",
                "sentinel announce-ip $alias",
                "sentinel announce-port ${RedisContainer.PORT}",
                "sentinel monitor $MASTER $FIRST ${RedisContainer.PORT} 2",
                "sentinel down-after-milliseconds $MASTER 2000",
                "sentinel failover-timeout $MASTER 10000",
                "sentinel parallel-syncs $MASTER 1",
            ).joinToString(separator = "\n", postfix = "\n")
            val container = RedisContainer(
                arguments = emptyList(),
                files = mapOf(CONFIGURATION to configuration),
                network = network,
                alias = alias,
                ready = MONITORING,
            )
            return container.withCommand("redis-server $CONFIGURATION --sentinel")
        }
    }
}
