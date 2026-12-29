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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.transport.TransportApi
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.TimeSource

internal fun configurationOf(
    timeSource: TimeSource.WithComparableMarks? = TimeSource.Monotonic,
    isPlain: Boolean = true,
    configure: ClientBuilder.() -> Unit = {},
): ClientConfiguration {
    val builder = ClientBuilder()
    if (isPlain) builder.tls { isDisabled = true }
    timeSource?.let { source -> builder.telemetry { this.timeSource = source } }
    builder.configure()
    return builder.build()
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.clientOf(
    transport: TransportApi,
    isTimed: Boolean = true,
    isPlain: Boolean = true,
    parent: CoroutineScope = backgroundScope,
    configure: ClientBuilder.() -> Unit = {},
): Client = Client(
    configuration = configurationOf(
        timeSource = testScheduler.timeSource.takeIf { isTimed },
        isPlain = isPlain,
        configure = configure,
    ),
    transport = transport,
    parent = parent,
    dispatcher = UnconfinedTestDispatcher(testScheduler),
)

internal fun <T> Outcome<T, ClientFailure>.failure(): ClientFailure? = (this as? Outcome.Failure)?.failure

internal fun <T> Outcome<T, ClientFailure>.value(): T? = (this as? Outcome.Success)?.value

internal inline fun <reified F : ClientFailure> Outcome<*, ClientFailure>.failsWith(): F {
    val failure = (this as? Outcome.Failure)?.failure
    return failure.shouldBeInstanceOf<F>()
}
