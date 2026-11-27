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

package com.davils.kredis.scripting.fixture

import com.davils.kredis.core.Client
import com.davils.kredis.core.Protocol
import com.davils.kredis.core.command.Key
import com.davils.kredis.fixture.client.TestClients
import com.davils.kredis.fixture.server.Servers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

private val names = AtomicLong(0)

internal val protocols: List<Protocol> = listOf(Protocol.Resp3, Protocol.Resp2)

internal fun uniqueName(prefix: String): String = "${prefix}_${names.incrementAndFetch()}_${System.nanoTime()}"

internal fun unique(prefix: String): Key = Key.of(uniqueName(prefix))

internal suspend fun connected(protocol: Protocol, block: suspend (Client) -> Unit) {
    coroutineScope {
        val owner = CoroutineScope(coroutineContext + Job())
        val client = TestClients.plain(owner, Servers.plain) { this.protocol = protocol }
        try {
            block(client)
        } finally {
            client.close()
            owner.cancel()
        }
    }
}
