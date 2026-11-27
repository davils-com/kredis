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

package com.davils.kredis.benchmark

import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.redis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.future
import java.util.concurrent.Executors

internal class Loopback(valueSize: Int) : AutoCloseable {
    private val dispatcher = Executors.newFixedThreadPool(THREADS).asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val responder = Responder(valueSize)

    val client: Client = redis(scope, dispatcher) {
        endpoint {
            host = responder.host
            port = Port(responder.port)
        }
        tls { isDisabled = true }
    }

    init {
        settled(joined { client.connect() })
    }

    fun <T> joined(block: suspend CoroutineScope.() -> T): T = scope.future(block = block).join()

    fun <T> settled(outcome: Outcome<T, ClientFailure>): T = when (outcome) {
        is Outcome.Success -> outcome.value
        is Outcome.Failure -> error("The responder failed the call: ${outcome.failure}")
    }

    override fun close() {
        client.close()
        scope.cancel()
        dispatcher.close()
        responder.close()
    }

    private companion object {
        private const val THREADS: Int = 4
    }
}
