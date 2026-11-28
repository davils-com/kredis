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

import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.sentinel.internal.DataPeer
import com.davils.kredis.sentinel.internal.PeerConnector
import com.davils.kredis.sentinel.internal.SentinelPeer

internal class CheckedConnector(
    private val fake: FakeConnector,
    private val real: PeerConnector,
    private val refused: Set<ServerAddress> = emptySet(),
    private val isProbing: Boolean = true,
) : PeerConnector {
    override fun sentinel(address: ServerAddress): SentinelPeer = fake.sentinel(address)

    override fun data(primary: ServerAddress, replicas: List<ServerAddress>): DataPeer {
        check(primary !in refused) { "A connector that refuses this primary" }
        real.data(primary, replicas).close()
        return fake.data(primary, replicas)
    }

    override fun probe(address: ServerAddress): DataPeer {
        check(isProbing) { "A connector that cannot reach the replicas" }
        return fake.probe(address)
    }
}
