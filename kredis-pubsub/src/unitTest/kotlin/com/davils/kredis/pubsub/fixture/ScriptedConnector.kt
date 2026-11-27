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

package com.davils.kredis.pubsub.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.pubsub.internal.PushConnection
import com.davils.kredis.pubsub.internal.PushConnector
import java.util.concurrent.ConcurrentLinkedQueue

internal val REFUSED: ClientFailure = ClientFailure.Connection(Phase.Connect)

internal class ScriptedConnector(results: List<Outcome<ScriptedConnection, ClientFailure>>) : PushConnector {
    private val pending = ConcurrentLinkedQueue(results)

    private val attempts = ConcurrentLinkedQueue<Outcome<ScriptedConnection, ClientFailure>>()

    val count: Int get() = attempts.size

    override suspend fun connect(): Outcome<PushConnection, ClientFailure> {
        val next = pending.poll() ?: Outcome.Failure(REFUSED)
        attempts += next
        return next
    }
}
