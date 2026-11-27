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

import com.davils.konnect.core.port.Port

public class RedisServer(private val container: RedisContainer) : AutoCloseable {
    public val host: String get() = container.host

    public val port: Port get() = Port(container.getMappedPort(RedisContainer.PORT))

    public val networkAddress: String
        get() {
            val networks = container.containerInfo.networkSettings.networks
            val network = networks.values.first()
            return network.ipAddress.orEmpty()
        }

    public fun started(): RedisServer {
        if (!container.isRunning) container.start()
        return this
    }

    public fun cli(vararg arguments: String): String = cli(arguments.toList())

    @Suppress("SpreadOperator")
    public fun cli(arguments: List<String>): String {
        val command = (listOf("redis-cli") + arguments).toTypedArray()
        val result = container.execInContainer(*command)
        return result.stdout.trim()
    }

    public fun pause() {
        container.dockerClient.pauseContainerCmd(container.containerId).exec()
    }

    public fun resume() {
        container.dockerClient.unpauseContainerCmd(container.containerId).exec()
    }

    override fun close() {
        container.stop()
    }

    override fun toString(): String = "RedisServer($host:${port.value})"
}
