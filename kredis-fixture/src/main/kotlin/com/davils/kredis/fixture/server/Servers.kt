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

import com.davils.kredis.fixture.pki.TestPki
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.testcontainers.containers.Network
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
public object Servers {
    public const val USER: String = "kredis"
    public const val PASSWORD: String = "kredis-secret"
    public const val PRIMARY: String = "primary"

    private const val SYNCED: String = ".*MASTER <-> REPLICA sync: Finished with success.*"

    private const val TLS: String = "/tls"
    private const val PORT_FLAG: String = "--port"
    private const val PORT_VALUE: String = "${RedisContainer.PORT}"
    private const val CERTIFICATE: String = "$TLS/server.crt"
    private const val KEY: String = "$TLS/server.key"
    private const val AUTHORITY: String = "$TLS/ca.crt"
    private const val LOCAL_ADDRESS: String = "127.0.0.1"

    private val lock = Mutex()
    private val databases = AtomicInt(0)
    private var securedServer: RedisServer? = null
    private var clusterServers: ClusterServers? = null
    private var sentinelServers: SentinelServers? = null

    private val users: List<String> = listOf(
        "--user", "default", "off",
        "--user", USER, "on", ">$PASSWORD", "~*", "&*", "+@all",
    )

    public val plain: RedisServer by lazy {
        RedisServer(
            RedisContainer(listOf(PORT_FLAG, PORT_VALUE)),
        ).started()
    }

    public val replicated: Replicated by lazy { Replicated.started() }

    public suspend fun secured(): RedisServer = lock.withLock {
        securedServer ?: securedOf(TestPki.shared()).also { server -> securedServer = server }
    }

    public suspend fun cluster(): ClusterServers = lock.withLock {
        clusterServers ?: ClusterServers.started().also { servers -> clusterServers = servers }
    }

    public suspend fun sentinel(): SentinelServers = lock.withLock {
        sentinelServers ?: SentinelServers.started().also { servers -> sentinelServers = servers }
    }

    public fun database(): Int = databases.incrementAndFetch() % RedisContainer.DATABASES

    private suspend fun securedOf(pki: TestPki): RedisServer {
        val material = pki.server(listOf(TestPki.HOST, LOCAL_ADDRESS))
        val arguments = listOf(
            PORT_FLAG, "0",
            "--tls-port", PORT_VALUE,
            "--tls-cert-file", CERTIFICATE,
            "--tls-key-file", KEY,
            "--tls-ca-cert-file", AUTHORITY,
            "--tls-auth-clients", "optional",
            "--tls-protocols", "TLSv1.3",
        ) +
            users
        val files = mapOf(CERTIFICATE to material.chain, KEY to material.key, AUTHORITY to material.authority)
        return RedisServer(RedisContainer(arguments, files)).started()
    }

    public class Replicated private constructor(public val primary: RedisServer, public val replica: RedisServer) {
        public companion object {
            internal fun started(): Replicated {
                val network = Network.newNetwork()
                val primary = RedisContainer(
                    arguments = listOf(PORT_FLAG, PORT_VALUE),
                    network = network,
                    alias = PRIMARY,
                )
                val replica = RedisContainer(
                    arguments = listOf(
                        PORT_FLAG,
                        PORT_VALUE,
                        "--replicaof",
                        PRIMARY,
                        PORT_VALUE,
                    ),
                    network = network,
                    ready = SYNCED,
                )
                return Replicated(primary = RedisServer(primary).started(), replica = RedisServer(replica).started())
            }
        }
    }
}
