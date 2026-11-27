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

package com.davils.kredis.core.replica

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.Limits
import com.davils.kredis.core.ViolationCodes
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress

/**
 * The replicas of a client as [ReplicasBuilder] describes them.
 *
 * @since 1.0.0
 */
public class ReplicasConfiguration internal constructor(builder: ReplicasBuilder) : Validatable {
    private val named: List<Pair<Host?, Port>> =
        builder.replicas.map { (host, port) -> Host.parseOrNull(host) to port }

    private val replicas: List<Pair<Host?, Port>> get() = named

    /**
     * Where read-only commands run.
     *
     * @since 1.0.0
     */
    public val readFrom: ReadFrom = builder.readFrom

    /**
     * The replicas, in the order they were named.
     *
     * @since 1.0.0
     */
    public val addresses: List<ServerAddress> =
        named.mapNotNull { (host, port) -> host?.let { found -> ServerAddress(found, port) } }.immutableList()

    override fun ValidationScope.validate() {
        each(::replicas, named) { (host, port) ->
            if (host == null) fail("must be a host name or an IP address", ViolationCodes.INVALID_HOST)
            if (port == Port.MIN) fail("must not use port 0", ViolationCodes.INVALID_HOST)
        }
        if (named.size > Limits.MAX_REPLICAS) {
            fail(::replicas, "must name at most ${Limits.MAX_REPLICAS} replicas", ViolationCodes.INVALID_SIZE)
        }
        if (addresses.distinct().size != addresses.size) {
            fail(::replicas, "must not name a replica twice", ViolationCodes.DUPLICATE_ADDRESS)
        }
        if (readFrom != ReadFrom.Replica || named.isNotEmpty()) return
        fail(::readFrom, "needs at least one replica", ViolationCodes.INVALID_SIZE)
    }

    override fun toString(): String = "ReplicasConfiguration(readFrom=$readFrom, replicas=${addresses.size})"
}
