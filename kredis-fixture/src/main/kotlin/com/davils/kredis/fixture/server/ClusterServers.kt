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

import org.testcontainers.containers.Network
import org.testcontainers.lifecycle.Startables

public class ClusterServers private constructor(public val nodes: Map<String, RedisServer>) : AutoCloseable {
    public val seed: RedisServer get() = nodes.values.first()

    public val primaries: List<RedisServer> get() = nodes.values.filter { server -> roleOf(server) == PRIMARY }

    public val replicas: List<RedisServer> get() = nodes.values.filter { server -> roleOf(server) == REPLICA }

    public fun aliasOf(server: RedisServer): String = nodes.entries.first { (_, node) -> node == server }.key

    public suspend fun awaitHealthy() {
        Readiness.awaitUntil { nodes.values.all(::isHealthy) }
    }

    override fun close() {
        nodes.values.forEach(RedisServer::close)
    }

    override fun toString(): String = "ClusterServers(${nodes.size} nodes)"

    private fun created() {
        val addresses = nodes.values.map { server -> "${server.networkAddress}:${RedisContainer.PORT}" }
        val arguments = listOf("--cluster", "create") + addresses + listOf("--cluster-replicas", "1", "--cluster-yes")
        seed.cli(arguments)
    }

    public companion object {
        public const val SIZE: Int = 6
        public const val PREFIX: String = "node-"

        private const val PRIMARY: String = "master"
        private const val REPLICA: String = "slave"
        private const val PORT_FLAG: String = "--port"

        public suspend fun started(): ClusterServers {
            val network = Network.newNetwork()
            val aliases = List(SIZE) { index -> "$PREFIX${index + 1}" }
            val containers = aliases.map { alias -> containerOf(alias, network) }
            Startables.deepStart(containers).join()
            val servers = ClusterServers(aliases.zip(containers.map(::RedisServer)).toMap())
            servers.created()
            servers.awaitHealthy()
            return servers
        }

        private fun containerOf(alias: String, network: Network): RedisContainer = RedisContainer(
            arguments = listOf(
                PORT_FLAG, "${RedisContainer.PORT}",
                "--cluster-enabled", "yes",
                "--cluster-bus-port-protected-mode", "no",
                "--cluster-node-timeout", "2000",
                "--cluster-announce-hostname", alias,
                "--cluster-preferred-endpoint-type", "hostname",
                "--appendonly", "no",
            ),
            network = network,
            alias = alias,
        )

        private fun roleOf(server: RedisServer): String {
            val role = server.cli("ROLE")
            return role.lineSequence().first()
        }

        private fun isHealthy(server: RedisServer): Boolean {
            val info = server.cli("CLUSTER", "INFO")
            val replication = server.cli("INFO", "replication")
            val isLinked = roleOf(server) == PRIMARY || "master_link_status:up" in replication
            return "cluster_state:ok" in info && "cluster_known_nodes:$SIZE" in info && isLinked
        }
    }
}
