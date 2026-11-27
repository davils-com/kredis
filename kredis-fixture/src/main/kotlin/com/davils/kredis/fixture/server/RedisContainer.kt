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

import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.Network
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.utility.DockerImageName

private const val READABLE: Int = 0b110_100_100

public class RedisContainer(
    arguments: List<String>,
    files: Map<String, String> = emptyMap(),
    network: Network? = null,
    alias: String? = null,
    ready: String = READY,
) : GenericContainer<RedisContainer>(DockerImageName.parse(IMAGE)) {
    init {
        withExposedPorts(PORT)
        withCommand((listOf("redis-server", "--databases", "$DATABASES") + arguments).joinToString(" "))
        waitingFor(Wait.forLogMessage(ready, 1))
        files.forEach { (path, text) -> withCopyToContainer(Transferable.of(text.encodeToByteArray(), READABLE), path) }
        network?.let { found -> withNetwork(found) }
        alias?.let { name -> withNetworkAliases(name) }
    }

    public companion object {
        public const val IMAGE: String =
            "redis:8.10.3-trixie@sha256:f245f4c83b84a9e9a0588da1c9456e579455310f0945d5db52cd2ba27f2000cc"
        public const val PORT: Int = 6379
        public const val DATABASES: Int = 256
        public const val READY: String = ".*Ready to accept connections.*"
    }
}
