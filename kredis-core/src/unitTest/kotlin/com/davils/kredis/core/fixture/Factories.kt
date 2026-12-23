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

package com.davils.kredis.core.fixture

import com.davils.kontinuity.core.environment
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.ServerInfo
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.connection.ConnectionFactory
import com.davils.kredis.core.internal.connection.ConnectionObserver
import com.davils.kredis.core.internal.connection.ConnectionWiring
import com.davils.kredis.core.internal.connection.Recorder
import com.davils.kredis.core.internal.resilience.Guards
import com.davils.kredis.core.internal.transport.TransportApi
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

private fun silent(): ConnectionObserver = object : ConnectionObserver {
    override fun opened(node: String, connection: Long, info: ServerInfo, duration: Duration) = Unit

    override fun failed(node: String, failure: ClientFailure, duration: Duration) = Unit

    override fun reauthenticationFailed(node: String, connection: Long, failure: ClientFailure) = Unit
}

@OptIn(ExperimentalAtomicApi::class)
internal fun TestScope.factoryOf(configuration: ClientConfiguration, transport: TransportApi): ConnectionFactory {
    val resilience = environment {
        timeSource = testScheduler.timeSource
        scope(backgroundScope)
    }
    return ConnectionFactory(
        configuration = configuration,
        address = configuration.endpoint.address,
        transport = transport,
        scope = backgroundScope,
        guard = Guards(configuration, resilience).connect,
        wiring = ConnectionWiring(resolver = { emptyList() }, listener = Recorder(), observer = silent()),
    )
}
