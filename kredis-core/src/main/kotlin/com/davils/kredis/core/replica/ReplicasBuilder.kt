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

package com.davils.kredis.core.replica

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kredis.core.endpoint.ServerAddress

/**
 * Names the replicas of the primary of a client and decides which reads they serve. A replica uses the TLS, the
 * credentials and the database of the client; a read-only command goes to a replica that serves, in turn, unless
 * [readFrom] keeps it on the primary. A replica stops serving when its connection fails or when `ROLE` says it lost
 * its link to the primary, and starts again when the heartbeat finds it healthy.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ReplicasBuilder internal constructor() : ValidatingBuilder<ReplicasConfiguration>() {
    override val subject: String get() = "replicas"

    internal val replicas: MutableList<Pair<String, Port>> = mutableListOf()

    /**
     * Where read-only commands run; [ReadFrom.Primary] by default.
     *
     * @since 1.0.0
     */
    public var readFrom: ReadFrom = ReadFrom.Primary
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a replica, at most `Limits.MAX_REPLICAS`.
     *
     * @param host the host name or IP address.
     * @param port the port; [ServerAddress.DEFAULT_PORT] by default.
     * @since 1.0.0
     */
    public fun replica(host: String, port: Port = ServerAddress.DEFAULT_PORT) {
        checkOpen()
        replicas += host to port
    }

    override fun assemble(): ReplicasConfiguration = ReplicasConfiguration(this)
}
